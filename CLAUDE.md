# CLAUDE.md: 개발 가이드

> 상태: 결정 (2026-12-02 작성, 2026-12-05 개정). 이 파일은 과제 제출물 가운데 "AI 지침 파일"(과제 정의서 §6)에 해당합니다.

이 문서는 이 저장소에서 개발하는 사람과 AI가 함께 지켜야 할 원칙과 컨벤션, 그리고 작업을 마쳤다고 판단하는 기준을 정리한 것입니다. 코드를 쓰기 전에 이 문서를 읽고, 하려는 변경이 아래 원칙에 어긋나지 않는지 먼저 점검합니다. 이 저장소의 규칙은 사용자 전역 지침보다 우선합니다. 과제가 작업 순서가 드러나는 커밋 이력과 AI 활용 기록을 요구하고, 사용자가 그에 맞춰 규칙을 정했기 때문입니다.

지향하는 바는 세 가지입니다. 첫째, 경계와 책임을 분명히 하고 모든 변경을 검증할 수 있게 합니다. 둘째, 문서와 코드를 항상 일치시킵니다. 설계 문서에 적은 내용은 코드에 반영되어야 하고, 코드가 바뀌면 문서도 같은 작업에서 바뀌어야 합니다. 셋째, 선택과 집중입니다. 요구를 벗어난 기능은 넣지 않고, 하지 않기로 한 것은 이유를 남깁니다.

이 프로젝트는 카드, 배달앱(배달의민족·쿠팡이츠·요기요), 네이버 스마트스토어 매출을 하나의 표준 포맷으로 받아 적재하고, 사업장·영업일마다 당일 첫 매출 알림을 콘솔에 정확히 1회 출력하며, 적재한 매출마다 입금예정일(+2 영업일)을 채우는 채용 과제입니다. 문서 목록과 읽는 순서는 [docs/README.md](docs/README.md)에 있습니다.

---

## 1. 실행

JDK 21을 씁니다. Gradle 툴체인이 21로 고정되어 있고, Docker가 켜져 있어야 합니다. `bootRun`은 Spring Boot의 Docker Compose 지원으로 PostgreSQL과 Prometheus를 띄우고, 테스트는 Testcontainers로 PostgreSQL을 띄웁니다.

```bash
./gradlew build    # 컴파일과 전체 테스트(작업을 마치기 전에 반드시 통과)
./gradlew test     # 테스트만
./gradlew bootRun  # 애플리케이션 실행(8080, local 프로파일)
```

`bootRun`과 테스트는 `local` 프로파일로 실행되어 `db/seed`의 샘플 사업장이 함께 들어갑니다. 운영 마이그레이션 위치(`db/migration`)에는 샘플 데이터를 넣지 않습니다. 기술 스택과 버전의 근거는 [docs/TECH_STACK.md](docs/TECH_STACK.md)에 있습니다.

## 2. 아키텍처 원칙

### 패키지와 의존 방향

기능 패키지는 `revenue`(매출 레코드와 테이블 매핑, 그리고 그 유스케이스인 적재 API와 입금예정일 보강), `notification`(첫 매출 알림), `calendar`(공휴일과 영업일 계산), `business`(사업장)입니다. 그 밖에 공용 상수(시간대, 지표 이름)를 두는 `common`과 스프링 설정을 두는 `config`가 있고, `common`은 다른 패키지에 의존하지 않습니다. 의존은 한 방향으로만 흐릅니다. `notification`은 `revenue`, `business`, `common`에, `revenue`는 `calendar`와 `common`에, `config`는 `common`에 의존하고, `calendar`는 다른 패키지에 의존하지 않습니다. `revenue`는 `notification`을 모르고, 새로 저장한 승인을 트랜잭션 안의 동기 이벤트(`ApprovalsStoredEvent`)로 알릴 뿐입니다([D-02](docs/DESIGN_DECISIONS.md)). 순환 의존은 허용하지 않습니다. 두 기능이 서로를 필요로 하면 함께 쓰는 타입을 더 아래 패키지로 내리거나, 아래 기능이 이벤트를 발행하고 위 기능이 받게 해 방향을 뒤집습니다(예: `revenue`의 `ApprovalsStoredEvent`를 `notification`이 받음). 구체 구조와 흐름은 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)에 있습니다.

기능 패키지 안은 역할에 따라 `api`(컨트롤러, 예외 처리기), `application`(서비스, 입력 검증, 이벤트, 예외), `domain`(도메인 타입), `persistence`(엔티티, 리포지토리)로 나눕니다. 유스케이스가 여럿인 기능은 `application` 아래를 유스케이스마다 나눕니다(예: `revenue/application/ingest`, `revenue/application/deposit`). 파일이 몇 개뿐인 패키지는 나누지 않습니다.

계층 사이에서 데이터만 나르는 클래스(요청·응답 DTO, 처리 결과, 행 타입)는 그 클래스를 가진 계층의 `dto` 하위 패키지에 둡니다(예: `revenue/api/dto`, `revenue/application/ingest/dto`, `notification/persistence/dto`). 동작이 있는 도메인 값과 이벤트는 `dto`로 옮기지 않고 원래 계층에 둡니다.

### 다중 인스턴스 전제

운영은 인스턴스 여러 개가 하나의 PostgreSQL을 함께 쓰고 하루 수백만 건을 처리한다고 전제합니다([D-07](docs/DESIGN_DECISIONS.md)). 그래서 한 번만 일어나야 하는 처리는 JVM 메모리가 아니라 DB 유일 제약과 원자적 SQL로 보장합니다. 대량 처리는 배치로 하고, 주기 작업은 `FOR UPDATE SKIP LOCKED`로 인스턴스끼리 행을 나눠 처리합니다.

### 영속성: JPA와 SQL

모든 테이블은 JPA 엔티티로 매핑하고, 애플리케이션이 뜰 때 `ddl-auto=validate`로 스키마와 맞는지 검증합니다. 엔티티 하나를 잠그고 바꾸는 처리(알림 출력, 입금예정일 보강)는 Spring Data JPA로 합니다. JPA로 표현할 수 없는 처리, 즉 적재의 여러 행 `INSERT … ON CONFLICT DO NOTHING RETURNING`, 원문 jsonb 비교, 알림 후보 선택(`INSERT … SELECT DISTINCT ON`)은 `JdbcTemplate` SQL로 둡니다. 레코드 하나가 요청 전체를 실패시키지 않게 하고 레코드마다 결과를 가르려면 충돌 처리 INSERT가 돌려주는 행이 필요하기 때문입니다([D-03](docs/DESIGN_DECISIONS.md)).

엔티티 규칙은 다음과 같습니다.

- 승인 행과 취소 행은 모두 `revenue`에 있습니다. 행 전체는 읽기만 하는 엔티티 `RevenueEntity`로 매핑하고, 입금예정일 보강은 계산에 필요한 컬럼과 보강 컬럼만 담은 `DepositTargetEntity`로 합니다. 보강이 행 전체를 잠가 읽으면 묶음마다 jsonb 원문까지 가져오기 때문입니다([LOAD_TEST](docs/LOAD_TEST.md) 9절). 이 행은 적재 SQL이 넣으므로 애플리케이션은 두 엔티티를 만들지 않습니다. 적재 뒤 바뀌지 않는 컬럼은 `updatable = false`로 둡니다. 그래야 UPDATE가 바뀌는 컬럼만 담은 같은 문장이 되어 JDBC 배치로 묶이고, jsonb 원문을 다시 보내지 않습니다.
- 다른 엔티티에 딸린 행에서 값 몇 개만 읽을 때는 연관 엔티티를 불러오지 않고 JPQL 프로젝션으로 읽습니다(예: 알림 출력의 `FirstSaleNotificationRepository.findPrinted`).
- 상태 변경은 엔티티 메서드로 하고, 메서드는 평범한 값(날짜, 시각)을 받습니다. 다른 기능의 계산 결과 타입을 엔티티가 알면 의존 방향이 거꾸로 됩니다.
- 잠금 쿼리는 `PESSIMISTIC_WRITE`와 잠금 대기시간 `-2`(PostgreSQL에서 `FOR NO KEY UPDATE … SKIP LOCKED`)로 씁니다. 상태 조건은 바인드 파라미터가 아니라 JPQL 리터럴로 씁니다. 파라미터로 넘기면 일반 계획이 부분 인덱스(`WHERE deposit_status = 'PENDING'`)를 쓰지 못하기 때문입니다.
- 테이블의 기본키 컬럼 이름은 `id`, 다른 테이블을 가리키는 컬럼은 `<테이블>_id`로 씁니다.

### 스키마와 마이그레이션

DDL은 Flyway 마이그레이션 SQL로 관리하고, `IF (NOT) EXISTS`로 다시 실행해도 같은 결과가 나오게 씁니다. 제출 전까지 배포한 적이 없어, 2026-12-04에 V1~V4를 `V1__create_schema.sql` 하나로 합쳤습니다(사용자, [ERD.md](docs/ERD.md) 머리말). 이제부터 이미 적용된 마이그레이션은 주석까지 포함해 고치지 않습니다. 체크섬이 바뀌면 기존 DB에서 검증이 실패하기 때문입니다. 바꿀 것은 새 버전 파일로 추가합니다. 예외로, 제출 전까지는 배포한 DB가 없으므로 사용자가 정하면 V1을 직접 고칠 수 있습니다(2026-12-04 `deposit_attempts` 삭제, [D-01](docs/DESIGN_DECISIONS.md)). 이때는 이전 V1로 만든 로컬 DB를 `docker compose down -v`로 지우고 다시 만듭니다. V1을 고칠지 새 버전 파일을 추가할지는 사용자에게 먼저 묻고, 선택지에 이 규칙을 함께 적습니다.

공휴일 데이터는 연도마다 공식 출처(월력요항 등)로 확인해 새 마이그레이션으로 추가하고, 출처를 SQL 주석에 적습니다. 다음 연도 목록은 연말 전에 넣습니다. 빠뜨리면 그 연도의 입금예정일이 주말만 빼고 계산되고, 이를 알리는 신호가 없습니다([ERD.md](docs/ERD.md) 3.5절). 이 방식은 공휴일 API를 주기적으로 호출해 테이블을 채우는 후속 작업 전까지의 임시 방식입니다.

### 외부 데이터와 API

외부에서 받은 데이터는 보정하거나 추정하지 않고 원문 그대로 저장합니다. 값이 서로 어긋나면 검증 단계에서 드러나게 합니다. 같은 키, 같은 종류인데 내용이 다른 재전송은 저장하지 않고 응답, 로그, 지표로 드러냅니다([ERD.md](docs/ERD.md) E-8). 공개 API는 `/api/v1/**` 아래에 둡니다. 적재 API의 계약은 [docs/API.md](docs/API.md)에 있습니다.

## 3. 코딩 컨벤션

### Kotlin

클래스와 enum은 PascalCase, 함수와 변수는 camelCase, 상수는 UPPER_SNAKE로 씁니다. 이름은 하는 일을 드러내게 짓습니다. 예를 들어 표시 문자열을 돌려주는 함수는 `of`가 아니라 `displayNameOf`로 짓습니다. 주석은 무엇을 하는지가 아니라 왜 그렇게 했는지를 설명합니다. 강제 언랩(`!!`)은 쓰지 않습니다. 클래스(엔티티, 리포지토리, DTO, 예외, 열거형 등)는 파일 하나에 하나씩 둡니다. 상수만 모은 object는 함께 쓰는 것끼리 한 파일에 둘 수 있습니다(예: `common/Metrics.kt`의 `MetricNames`, `MetricTags`).

### 의존성 주입과 설정

의존성은 생성자로 주입합니다. 생성자로 주입받는 의존성의 프로퍼티 이름은 타입 이름을 camelCase로 그대로 씁니다(예: `revenueIngestWriter`, `firstSaleNotificationPayloadFactory`, `jdbcTemplate`). `writer`, `parser`, `repository`처럼 줄이지 않고, 목록은 복수형으로 씁니다(예: `channelFieldsParsers`). 테스트 클래스가 주입받는 빈도 같습니다.

다른 빈을 주입받지 않고 상태도 없는 클래스는 Spring 빈으로 등록하지 않습니다. 함수만 있으면 Kotlin `object`로, 고정된 값 목록이면 enum으로 둡니다(예: `ChannelName`). 의존성이 생기면 그때 빈으로 바꿉니다. 목록으로 주입받아 고르는 전략 구현과, 테스트에서 갈아 끼우는 포트 구현(예: `NotificationOutput`의 `ConsoleNotificationOutput`)은 상태가 없어도 빈으로 둡니다. 관련된 설정 값은 `@ConfigurationProperties` data class로 묶습니다(예: `DepositEnrichmentProperties`).

### 채널별 처리

revenue_type마다 달라지는 채널 필드 해석과 채널별 판단(예: 네이버 배송비 라인)은 `ChannelFieldsParser` 전략 구현에 둡니다. 구현은 revenue_type마다 하나씩 `@Component` 클래스로 만들어 `revenue/application/ingest/channel/<타입>` 패키지에 두고, `RevenueRecordParser`가 목록으로 주입받아 revenue_type으로 고릅니다. 기동할 때 타입마다 전략이 정확히 하나씩 있는지 검사하므로, revenue_type을 추가하면 전략도 함께 추가합니다. 채널 밖의 코드는 채널을 알지 않고 `ChannelDetail`이 알려 주는 값만 봅니다(예: 알림 후보를 고르는 `FirstSaleNotificationEnqueuer`의 `firstSaleEligible`). 공통 필드 검증(`CommonFieldsParser`)과 `card_number` 제거 같은 보안 처리는 전략에 두지 않고 `RevenueRecordParser`의 공통 단계에서 합니다([D-05](docs/DESIGN_DECISIONS.md)).

### 입력 검증

레코드 하나의 값 때문에 적재 요청 전체가 실패하지 않게 합니다. DB가 거부하거나 바꿔 저장하는 값은 미리 INVALID로 거릅니다. 컬럼 길이와 U+0000·짝 없는 서로게이트는 `StorageConstraints`가, 날짜 범위는 `CommonFieldsParser`의 형식 검사가 거릅니다. 컬럼 길이나 타입을 바꾸는 마이그레이션을 추가하면 이 사전 검사도 함께 바꿉니다([D-05](docs/DESIGN_DECISIONS.md)).

### 의존성과 버전

Spring Boot BOM이 관리하는 의존성에는 버전을 적지 않고, BOM 밖에 있는 Kotest만 `kotest-bom`으로 고정합니다. 동적 버전(`+`)은 쓰지 않습니다. Docker 이미지는 `latest`를 쓰지 않고 [TECH_STACK.md](docs/TECH_STACK.md)에 적은 태그로 고정하며, `compose.yaml`과 Testcontainers 설정(`src/test/kotlin/.../support/TestcontainersConfiguration.kt`)의 PostgreSQL 태그와 시간대 설정을 같게 유지합니다.

Spring Boot 3 시절의 관용구(`spring-boot-starter-web`, `@MockBean`, `com.fasterxml.jackson.databind` 같은 Jackson 2 패키지 등)를 그대로 쓰지 않습니다. 단, Jackson 3에서도 애너테이션은 `com.fasterxml.jackson.annotation` 패키지를 그대로 씁니다([TECH_STACK.md](docs/TECH_STACK.md) 6.1절). 의존성이나 API를 추가할 때는 선택한 버전의 공식 문서로 확인합니다.

### JSON

API 응답과 알림 대기 행 `payload`의 JSON 키는 요청 형식(과제 정의서 §2)과 같은 snake_case입니다. `application.yaml`의 `spring.jackson.property-naming-strategy: SNAKE_CASE`로 맞추고, DTO 필드마다 `@JsonProperty`를 붙이지 않습니다. JSON 라이브러리는 Spring Boot 기본인 Jackson 3 하나만 씁니다.

### 시간

시간대는 `Asia/Seoul`로 명시하고, 현재 시각은 주입할 수 있는 `Clock`으로 읽습니다. 시간대 값은 `common/Kst.kt`의 `KST` 상수를 쓰고 `ZoneId.of("Asia/Seoul")`을 다시 만들지 않습니다. JVM 기본 시간대와 PostgreSQL 시간대도 `Asia/Seoul`로 맞추고, 시각 컬럼은 `timestamptz`로 둡니다([D-09](docs/DESIGN_DECISIONS.md)). 예외는 알림 지연을 재는 두 시각(`revenue.created_at`, `first_sale_notification.printed_at`)입니다. 인스턴스 사이의 시계 차이가 들어가지 않도록 둘 다 DB 시계(`clock_timestamp()`)로 기록합니다([D-06](docs/DESIGN_DECISIONS.md)).

### 민감 필드

`card_number`는 저장하지 않습니다([D-10](docs/DESIGN_DECISIONS.md)). `authorization_number`, `merchant_number`는 저장하되, 이 필드들과 `card_number`는 로그, 콘솔, 오류 메시지에 출력하지 않습니다.

## 4. 동시성과 트랜잭션

잠금 충돌 때 다시 실행하는 쓰기는 별도 빈의 `@Transactional` 메서드로 두고(예: `RevenueIngestWriter.store`), 재시도 루프는 트랜잭션이 없는 호출 쪽(예: `RevenueIngestService`)에 둡니다. 같은 클래스 안의 호출은 프록시를 거치지 않아 트랜잭션이 열리지 않고, 바깥에 트랜잭션이 있으면 PostgreSQL이 중단시킨 트랜잭션 안에서 다시 시도하게 되기 때문입니다. `TransactionTemplate`은 쓰지 않습니다.

적재는 데드락을 막으려고 쓰는 순서를 고정합니다. 테이블은 `revenue` → `first_sale_notification` 순서로 쓰고, 각 INSERT의 행은 유일 키 순서로 정렬합니다. `revenue`는 (source, source_txn_id, status) 순서(`RevenueRowKey`), `first_sale_notification`은 (business_id, business_date) 순서입니다([ERD.md](docs/ERD.md) 5절).

적재 트랜잭션의 동시 실행 상한(`revenue.ingest.max-concurrent-writes`)은 DB 연결 풀(`spring.datasource.hikari.maximum-pool-size`)보다 작게 둡니다. 남은 연결은 배경 작업(알림 출력, 입금예정일 보강)이 함께 씁니다. 배경 작업을 추가해도 전용 연결 풀을 만들지 않고, 연결을 오래 쥐지 않도록 한 번에 처리하는 양을 제한합니다([D-02](docs/DESIGN_DECISIONS.md)).

첫 매출 알림의 아웃박스 행은 적재 트랜잭션 안에서 만듭니다. `RevenueIngestWriter`가 새로 저장한 승인을 `ApprovalsStoredEvent`로 발행하면, `FirstSaleNotificationEnqueuer`가 같은 트랜잭션에서 동기로 받아 행을 넣습니다. 이 리스너는 `@Transactional(propagation = MANDATORY)`이므로 트랜잭션 밖에서 불리면 실패합니다. 알림은 커밋된 뒤에만 출력합니다(`@TransactionalEventListener(AFTER_COMMIT)`와 5초 주기 조회). 출력은 행 하나에 트랜잭션 하나이고, 행을 잠근 트랜잭션 안에서 출력 시각을 먼저 기록한 뒤 출력합니다. 출력한 뒤에 DB 작업이 실패하면 롤백되어 같은 알림을 다시 출력하기 때문입니다. 그 대신 출력이 어떤 예외로 실패하든 롤백되게 `rollbackFor = [Exception::class]`를 둡니다. Spring은 기본으로 checked 예외에서 커밋하므로, 그대로 두면 기록만 남고 알림이 빠집니다. 첫 매출 판정은 적재 트랜잭션의 유일 제약이 하고, 출력하는 쪽은 다시 판정하지 않습니다([D-02](docs/DESIGN_DECISIONS.md)).

## 5. 로깅

로그는 SLF4J로 남기고, 문자열 연결 대신 `{}` 자리표시자를 씁니다. 값은 `key=value` 형태로 이어 붙여 나중에 검색하고 집계할 수 있게 합니다(예: `Ignored conflicting record: source={}, sourceTxnId={}, status={}`). `warn`은 흡수할 수 있는 실패(잠금 충돌 재시도, 내용이 다른 재전송, 출력 실패)에, `info`는 주기 작업이 실제로 일을 했을 때 쓰고, 일이 없는 주기에는 남기지 않습니다. 민감 필드(3절)는 로그에 넣지 않습니다. 지표 이름과 태그 키는 `common/Metrics.kt`의 `MetricNames`, `MetricTags` 상수로 쓰고 문자열을 다시 적지 않습니다. 단, 테스트는 외부 계약인 지표 이름을 문자열로 확인합니다. 지표와 로그 목록은 [docs/MONITORING.md](docs/MONITORING.md)에 있습니다.

## 6. 테스트 전략

기능을 구현하거나 고친 뒤에는 관련 테스트를 실행하고 결과를 확인합니다. 순수한 판단 로직은 Spring 없이 도는 단위 테스트로, DB와 트랜잭션이 걸린 동작은 실제 PostgreSQL을 상대로 한 통합 테스트로 검증합니다. 정상 경로만 확인하고 끝내지 않고, 실패와 경합을 재현해 견고성을 증명합니다.

- **도구와 형식**: 테스트는 Kotest로 쓰고 JUnit Jupiter 테스트 클래스는 만들지 않습니다. 단위 테스트는 `DescribeSpec`으로 쓰고 Spring 컨텍스트를 띄우지 않습니다. 통합 테스트는 `BehaviorSpec`으로 쓰고 `@SpringBootTest`, Testcontainers 설정 `@Import`, `@ApplyExtension(SpringExtension::class)`를 붙입니다.
- **이름**: 테스트 클래스와 파일 이름은 Kotest 스타일과 상관없이 `<대상>Test`로 짓습니다(예: `RevenueIngestApiTest`).
- **컨테이너**: Testcontainers의 `@Testcontainers`/`@Container`는 JUnit Jupiter 확장이라 Kotest에서 동작하지 않으므로 쓰지 않습니다. 컨테이너는 `@TestConfiguration`의 `@Bean @ServiceConnection`으로 등록합니다.
- **데이터**: 과제 정의서 §2의 샘플 14건은 원문 JSON 그대로 테스트 픽스처로 씁니다. 공용 테스트 데이터는 `support/`의 픽스처(예: `revenueRecord()`)로 모아 재사용하고, 무작위 데이터가 필요하면 Kotest Arb(`kotest-property`)를 씁니다.
- **격리**: `BehaviorSpec`의 `given`·`when` 본문은 테스트 트랜잭션 밖에서 실행되어 롤백되지 않습니다. 그래서 통합 테스트의 데이터 격리는 트랜잭션 롤백에 기대지 않고, 시나리오를 시작할 때 테이블을 비웁니다([TECH_STACK.md](docs/TECH_STACK.md) 10.1절).
- **주기 작업**: 테스트에서는 주기 작업(`@Scheduled`)을 모두 끕니다(`src/test/resources/config/application.yaml`의 `scheduling.enabled: false`). 주기 작업이 테스트가 만든 행을 동시에 바꾸면 결과가 실행 순서에 따라 달라지기 때문입니다. 주기 작업의 동작은 그 메서드를 테스트에서 직접 호출해 시험합니다.
- **보장 검증**: 동시성처럼 실행 순서에 따라 결과가 달라지는 보장을 확인하는 테스트는, 그 보장을 만드는 코드(잠금, 정렬, 이벤트 발행 등)를 일부러 빼고 돌려서 실패하는지 확인합니다. 실패하지 않으면 테스트가 보장을 검증하지 못하는 것이므로 보강합니다.
- **트랜잭션 경계**: 트랜잭션 경계는 첫 SQL이 아닌 뒤쪽 SQL에서 실패를 일으켜, 먼저 쓴 행이 롤백되는지로 테스트합니다.

## 7. 문서화 규율

`README.md`에는 프로젝트 소개, 빌드와 실행 방법, 주요 설계 선택의 요약을 담습니다. 주제별 설명은 `docs/` 아래 위키로 나누고, 색인 `docs/README.md`에서 목록과 읽는 순서를 안내합니다. 어떤 변경이 설계에 영향을 주면 관련 문서를 같은 작업 안에서 함께 고쳐, 문서와 코드가 어긋난 상태를 남기지 않습니다.

- **형식**: 문서는 한국어로 쓰고, 파일 이름은 주제를 나타내는 `docs/UPPER_SNAKE.md` 형식을 따릅니다. 문서를 추가하면 색인에도 넣습니다. 문서 맨 위에는 상태(초안, 결정 등)와 날짜를 적습니다. 과제 정의서를 인용할 때는 절 번호(§1, §2.1 등)를 함께 적고, 추론한 내용은 "추론:"으로 표시합니다.
- **결정 기록**: 스펙 해석은 [SPEC_DECISIONS.md](docs/SPEC_DECISIONS.md)(S-NN), 설계는 [DESIGN_DECISIONS.md](docs/DESIGN_DECISIONS.md)(D-NN), 테이블 설계는 [ERD.md](docs/ERD.md)(E-N)에 기록합니다. 항목마다 근거, 선택지, 결정을 남기고, 결정한 날짜와 결정한 사람을 적습니다. 항목 ID는 문서와 코드 주석이 서로 참조하므로 한 번 붙인 번호는 바꾸지 않습니다.
- **결정의 근거**: 스펙의 모호한 지점은 임의로 정하지 않습니다. 상태가 "결정"인 항목만 구현 근거로 씁니다. 미결정 항목이 구현을 막으면 선택지와 추천안을 정리해 사용자에게 묻고, 결정이 나면 해당 문서의 상태와 근거를 바로 갱신합니다.
- **범위**: 요청받지 않은 기능이나 인프라는 추가하지 않습니다. 필요하다고 판단되면 근거와 함께 먼저 제안합니다.

### AI 활용 기록

- 사용자가 AI 결과를 고치거나 버리면, 무엇을 왜 바꿨는지 [AI_REVIEW_LOG.md](docs/AI_REVIEW_LOG.md)에 바로 추가합니다. 항목을 추가하면 README "AI 활용" 절의 요약 표에도 한 줄을 더합니다.
- 새 단계에서 AI 도구나 모델을 쓰면 README "AI 활용" 절의 도구 목록을 고칩니다.
- 세션 기록([ai-records/](ai-records/README.md))은 원본 세션 파일을 변환해 만듭니다. 사용자 이름과 경로, 이메일, 회사·서비스 이름, 과제 원문 링크, 다른 프로젝트 이름을 지우고, 지운 범위는 `ai-records/README.md` 첫머리에 적습니다. 공개 저장소이므로 커밋하기 전에 남은 정보가 없는지 패턴으로 검사합니다.

## 8. 작업 완료 기준

작업을 마쳤다고 말하기 전에 아래를 모두 만족하는지 점검합니다.

- [ ] `./gradlew build`가 통과합니다(컴파일과 전체 테스트).
- [ ] 새로 추가하거나 바꾼 동작에 대한 테스트가 있습니다. 동시성 보장을 바꿨다면 보장을 빼면 실패하는 것까지 확인했습니다.
- [ ] 실패하는 테스트를 끄거나 주석 처리하지 않았습니다.
- [ ] `TODO`, 디버그 출력, `!!` 같은 미완성 흔적이 남아 있지 않습니다.
- [ ] 패키지 의존에 순환이 없습니다.
- [ ] 설계에 영향을 준 변경이라면 관련 문서를 함께 고쳤습니다.
- [ ] AI 결과를 고친 작업이라면 AI 활용 기록을 남겼습니다.
- [ ] 요청 범위를 벗어난 변경이 없고, 하지 않기로 한 선택은 근거를 남겼습니다.

## 9. Git 워크플로와 저장소 위생

`main`에는 직접 커밋하거나 푸시하지 않습니다. 작업마다 최신 `main`에서 브랜치를 만들고, PR로만 `main`에 반영합니다. 브랜치 이름은 `<type>/<짧은-설명>` 형식을 씁니다(예: `docs/initial-drafts`, `feat/revenue-ingest`).

커밋은 원자적으로 나눕니다. 커밋 하나에는 논리적인 변경 하나만 담고, 각 커밋이 컴파일되고 테스트를 통과하는 상태를 유지합니다. 커밋 메시지는 `<type>: <영어 명령형 요약>` 형식으로 쓰고, 필요하면 본문에 배경을 적습니다. type은 `feat`, `fix`, `docs`, `test`, `refactor`, `build`, `ci`, `chore` 가운데 하나입니다. 커밋 이력 자체도 산출물입니다.

커밋, 브랜치 푸시, PR 생성은 사용자가 명시적으로 지시할 때만 합니다. 작업이 끝나도 자동으로 커밋하지 않고 변경을 작업 트리에 둔 채 보고합니다. PR 본문에는 변경 내용, 관련 문서 항목(S-xx, D-xx 등), 검증 방법과 결과를 적습니다.

머지하기 직전에 아래 두 조건을 직접 확인하고, 둘 다 만족할 때만 머지합니다.

- **CI**: `gh pr checks`에서 GitHub Actions의 `Build and test`([TECH_STACK.md](docs/TECH_STACK.md) 16절)가 통과해야 합니다. 실패했거나 진행 중이면 머지하지 않습니다. 이 체크가 없으면 통과로 보지 않고 사용자에게 묻습니다.
- **리뷰**: Claude 리뷰(`Claude code review`, [TECH_STACK.md](docs/TECH_STACK.md) 16.1절)의 종합 코멘트가 PR의 최신 커밋을 리뷰했고 판정이 "머지 가능"이어야 합니다. 판정이 "머지 불가"(유효한 P1·P2가 있음)이면 머지하지 않습니다. 판정이 "판정 보류"이거나, 리뷰 job이 실패·취소되었거나, 리뷰한 커밋이 최신 커밋과 다르면 사용자에게 묻습니다. P3만 남아 있으면 머지할 수 있습니다.

머지는 merge commit(`gh pr merge --merge`)으로만 합니다. squash merge는 과제가 금지한 squash에 해당하고, rebase merge는 커밋을 다시 만들어 해시를 바꾸므로 [AI_REVIEW_LOG.md](docs/AI_REVIEW_LOG.md)에 적은 커밋 해시가 `main`에서 맞지 않게 됩니다. squash, fixup·autosquash, force push로 이력을 다시 쓰지 않습니다. 리뷰나 CI 실패를 반영한 수정과 AI가 낸 결과를 고친 작업도 같은 PR에 별도 커밋으로 추가합니다.

저장소는 공개 저장소입니다(2026-12-03 전환). 과제를 낸 회사를 특정할 수 있는 정보(회사명, 서비스명, 과제 원문 링크)는 코드, 문서, 커밋 메시지, 브랜치 이름, PR 제목과 본문 어디에도 쓰지 않습니다. 문서와 기록에는 과제와 무관한 개인 정보, 다른 프로젝트 이름, 로컬 절대 경로를 넣지 않습니다.
