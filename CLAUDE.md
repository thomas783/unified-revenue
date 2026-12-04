# CLAUDE.md

> 상태: 초안 (2026-12-02, 2026-12-03 갱신). 이 파일은 과제 제출물 가운데 "AI 지침 파일"(과제 정의서 §6)에 해당합니다.

## 프로젝트

카드, 배달앱(배달의민족·쿠팡이츠·요기요), 네이버 스마트스토어 매출을 하나의 표준 포맷으로 받아 API로 단일 테이블에 적재하는 채용 과제입니다. 적재한 데이터를 기준으로 사업장·영업일마다 당일 첫 매출 알림을 콘솔에 정확히 1회 출력하고, 적재하는 매출마다 입금예정일(+2 영업일)을 계산합니다.

| 문서 | 내용 |
|---|---|
| `docs/00-assignment.md` | 과제 정의서의 요구사항 정리 |
| `docs/01-sample-data.md` | 샘플 데이터 14건 분석 |
| `docs/02-spec-ambiguities.md` | 스펙의 모호한 지점과 결정 상태 |
| `docs/03-design-considerations.md` | 설계 쟁점과 선택지 |
| `docs/04-domain-notes.md` | 카드·배달앱·스마트스토어 도메인 메모 |
| `docs/05-tech-stack.md` | 기술 스택과 버전 선택 근거 |
| `docs/06-submission-and-ai-usage.md` | 제출 요건과 AI 활용 기록 방침 |
| `docs/07-ai-review-log.md` | AI 결과를 고치거나 버린 기록 |
| `docs/08-questions-for-practitioners.md` | 현업에게 확인할 질문, 답이 없을 때의 가정, 사용자가 정한 항목 |
| `docs/09-erd.md` | ERD와 테이블 설계 |
| `docs/10-load-test.md` | 적재 API 부하 테스트 조건과 결과 |

## 기술 스택

2026-12-03에 정한 스택입니다. 버전과 근거는 `docs/05-tech-stack.md`를 따릅니다.

| 영역 | 사용 기술 |
|---|---|
| 언어와 런타임 | Kotlin 2.4.21, JDK 21(Gradle 툴체인) |
| 프레임워크 | Spring Boot 4.2.0, Spring Data JPA(Hibernate 7.4) |
| DB와 스키마 | PostgreSQL 18(`postgres:18.7`), Flyway 마이그레이션, `ddl-auto=validate` |
| 빌드 | Gradle Kotlin DSL, wrapper 9.9.3 |
| 테스트 | Kotest 6.2.7, Kotest Arb, Testcontainers |
| 부하 테스트 | k6(`grafana/k6:2.4.0`) |
| 관측성 | Micrometer, Prometheus(`prom/prometheus:v3.13.5`) |
| 로컬 실행 | Docker Compose(Spring Boot Docker Compose 지원) |
| CI | GitHub Actions(`.github/workflows/ci.yml`, PR과 `main` 푸시마다 `./gradlew build`). PR 자동 리뷰는 `.github/workflows/claude-review.yml` |

- Spring Boot BOM이 관리하는 의존성에는 버전을 적지 않습니다. BOM 밖에 있는 Kotest만 `kotest-bom`으로 고정합니다.
- Docker 이미지는 `latest`를 쓰지 않고 `docs/05-tech-stack.md`에 적은 태그로 고정합니다. `compose.yaml`과 Testcontainers 설정(`src/test/kotlin/.../support/TestcontainersConfiguration.kt`)의 PostgreSQL 태그와 시간대 설정은 같게 유지합니다.
- Spring Boot 3 시절의 관용구(`spring-boot-starter-web`, `@MockBean`, `com.fasterxml.jackson.databind` 같은 Jackson 2 패키지 등)를 그대로 쓰지 않습니다. 단, Jackson 3에서도 애너테이션은 `com.fasterxml.jackson.annotation` 패키지를 그대로 씁니다(`docs/05-tech-stack.md` 6.1절). 의존성이나 API를 추가할 때는 선택한 버전의 공식 문서로 확인합니다.

## 작업 원칙

- 스펙의 모호한 지점은 임의로 정하지 않습니다. `docs/02-spec-ambiguities.md`와 `docs/03-design-considerations.md`에서 상태가 "결정"인 항목만 구현 근거로 씁니다. 상태가 "가정(H-NN)"인 항목은 현업의 답이 오기 전까지 `docs/08-questions-for-practitioners.md`의 해당 질문에 적은 "답이 없을 때의 가정"을 구현 근거로 씁니다(2026-12-03 사용자 지시).
- 미결정 항목이 구현을 막으면 선택지와 추천안을 정리해 사용자에게 묻습니다. 결정이 나면 해당 문서의 항목 상태와 근거를 바로 갱신합니다.
- 외부에서 받은 데이터는 보정하거나 추정하지 않고 원문 그대로 저장합니다. 값이 서로 어긋나면 검증 단계에서 드러나게 합니다. 단, 같은 키, 같은 종류인데 내용이 다른 재전송은 저장하지 않고 응답, 로그, 지표로 드러냅니다(`docs/09-erd.md` E-8).
- 공휴일 데이터는 연도마다 공식 출처(월력요항 등)로 확인해 새 Flyway 마이그레이션으로 추가하고, 출처를 SQL 주석에 적습니다. 다음 연도 목록은 연말 전에 넣습니다(`docs/09-erd.md` 3.5절).
- 시간대는 `Asia/Seoul`로 명시하고, 현재 시각은 주입할 수 있는 `Clock`으로 읽습니다. 시간대 값은 `config/Kst.kt`의 `KST` 상수를 쓰고 `ZoneId.of("Asia/Seoul")`을 다시 만들지 않습니다. JVM 기본 시간대와 PostgreSQL 시간대도 `Asia/Seoul`로 맞추고, 시각 컬럼은 `timestamptz`로 둡니다(`docs/03-design-considerations.md` D-09).
- `card_number`는 저장하지 않습니다(`docs/03-design-considerations.md` D-10). `authorization_number`, `merchant_number`는 저장하되, 이 필드들과 `card_number`는 로그, 콘솔, 오류 메시지에 출력하지 않습니다.
- 운영은 인스턴스 여러 개가 하나의 PostgreSQL을 함께 쓰고 수백만 건 규모의 트래픽을 처리한다고 전제합니다(`docs/03-design-considerations.md` D-07). 한 번만 일어나야 하는 처리는 JVM 메모리가 아니라 DB 유일 제약과 원자적 SQL로 보장하고, 대량 처리는 배치로 하며, 주기 작업은 인스턴스끼리 행을 나눠 처리합니다.
- 클래스(엔티티, 리포지토리, DTO, 예외, 열거형 등)는 파일 하나에 하나씩 둡니다.
- 생성자로 주입받는 의존성의 프로퍼티 이름은 타입 이름을 camelCase로 그대로 씁니다(예: `revenueIngestWriter`, `firstSaleNotificationPayloadFactory`, `jdbcTemplate`). `writer`, `parser`, `repository`처럼 줄이지 않고, 목록은 복수형으로 씁니다(예: `channelFieldsParsers`). 테스트 클래스가 주입받는 빈도 같습니다.
- revenue_type마다 달라지는 채널 필드 해석과 채널별 판단(예: 네이버 배송비 라인)은 `ChannelFieldsParser` 전략 구현에 둡니다. 구현은 revenue_type마다 하나씩 `@Component` 클래스로 만들어 `ingest/application/channel/<타입>` 패키지에 두고, `RevenueRecordParser`가 목록으로 주입받아 revenue_type으로 고릅니다. 기동할 때 타입마다 전략이 정확히 하나씩 있는지 검사하므로, revenue_type을 추가하면 전략도 함께 추가합니다. 서비스는 채널을 알지 않고 `ChannelDetail`이 알려 주는 값(예: `firstSaleEligible`)만 봅니다. 공통 필드 검증과 `card_number` 제거 같은 보안 처리는 전략에 두지 않고 `RevenueRecordParser`의 공통 단계에서 합니다(`docs/03-design-considerations.md` D-05).
- 레코드 하나의 값 때문에 적재 요청 전체가 실패하지 않게 합니다. DB가 거부하거나 바꿔 저장하는 값(컬럼 길이, 날짜 범위, U+0000과 짝 없는 서로게이트)은 `RevenueRecordParser`가 미리 INVALID로 거릅니다. 컬럼 길이나 타입을 바꾸는 마이그레이션을 추가하면 이 사전 검사도 함께 바꿉니다(`docs/03-design-considerations.md` D-05).
- 적재 트랜잭션은 동시 실행 상한(`revenue.ingest.max-concurrent-writes`)을 DB 연결 풀보다 작게 두어 배경 작업(알림 출력, 입금예정일 보강 등)이 쓸 연결을 남깁니다. 배경 작업을 추가해도 전용 연결 풀을 만들지 않고 이 몫을 함께 씁니다. 배경 작업은 연결을 오래 쥐지 않도록 한 번에 처리하는 양을 제한합니다(`docs/03-design-considerations.md` D-02).
- 주기 작업(`@Scheduled`)은 테스트에서 끕니다(`src/test/resources/config/application.yaml`). 주기 작업이 테스트가 만든 행을 동시에 바꾸면 결과가 실행 순서에 따라 달라지기 때문입니다. 주기 작업의 동작은 그 작업의 메서드를 테스트에서 직접 호출해 시험합니다.
- 잠금 충돌 때 다시 실행하는 쓰기는 별도 빈의 `@Transactional` 메서드로 두고(예: `RevenueIngestWriter.store`), 재시도 루프는 트랜잭션이 없는 호출 쪽(예: `RevenueIngestService`)에 둡니다. 같은 클래스 안의 호출은 프록시를 거치지 않아 트랜잭션이 열리지 않고, 바깥에 트랜잭션이 있으면 PG가 중단시킨 트랜잭션 안에서 다시 시도하게 되기 때문입니다. `TransactionTemplate`은 쓰지 않습니다. 트랜잭션 경계는 첫 SQL이 아닌 뒤쪽 SQL에서 실패를 일으켜, 먼저 쓴 행이 롤백되는지로 테스트합니다.
- 다른 빈을 주입받지 않고 상태도 없는 클래스는 Spring 빈으로 등록하지 않습니다. 함수만 있으면 Kotlin `object`로 두고, 고정된 값 목록이면 enum으로 둡니다(예: `ChannelName`). 의존성이 생기면 그때 빈으로 바꿉니다. 단, 목록으로 주입받아 고르는 전략 구현은 상태가 없어도 빈으로 둡니다.
- 기능 패키지는 역할에 따라 `api`(컨트롤러, 요청·응답 DTO, 예외 처리기), `application`(서비스, 입력 검증, 처리 결과와 예외), `domain`(도메인 타입), `persistence`(리포지토리와 행 타입) 하위 패키지로 나눕니다(예: `ingest`). 파일이 몇 개뿐인 패키지는 나누지 않습니다.
- API 응답과 알림 대기 행 `payload`의 JSON 키는 요청 형식(§2)과 같은 snake_case입니다. `application.yaml`의 `spring.jackson.property-naming-strategy: SNAKE_CASE`로 맞추고, DTO 필드마다 `@JsonProperty`를 붙이지 않습니다. JSON 라이브러리는 Spring Boot 기본인 Jackson 3 하나만 씁니다.
- 테이블의 기본키 컬럼 이름은 `id`, 다른 테이블을 가리키는 컬럼은 `<테이블>_id`로 씁니다. 이미 적용된 Flyway 마이그레이션은 고치지 않고, 바꿀 것은 새 마이그레이션으로 추가합니다.
- 요청받지 않은 기능이나 인프라는 추가하지 않습니다. 필요하다고 판단되면 근거와 함께 먼저 제안합니다.

## 브랜치, 커밋, PR

이 저장소에서는 아래 규칙이 사용자 전역 지침보다 우선합니다. 과제가 작업 순서가 드러나는 커밋 이력을 요구하고, 사용자가 PR을 거쳐 `main`에 반영하는 방식을 정했기 때문입니다(2026-12-03).

- `main`에는 직접 커밋하거나 푸시하지 않습니다. 작업마다 최신 `main`에서 브랜치를 만들고, PR로만 `main`에 반영합니다. 브랜치 이름은 `<type>/<짧은-설명>` 형식을 씁니다(예: `docs/initial-drafts`, `feat/revenue-ingest`).
- 커밋은 원자적으로 나눕니다. 커밋 하나에는 논리적인 변경 하나만 담고, 각 커밋이 컴파일되는 상태를 유지합니다.
- 커밋 메시지는 `<type>: <영어 명령형 요약>` 형식으로 씁니다. type은 `feat`, `fix`, `docs`, `test`, `refactor`, `build`, `ci`, `chore` 가운데 하나입니다.
- 커밋, 브랜치 푸시, PR 생성은 사용자가 명시적으로 지시할 때만 합니다. 작업이 끝나도 자동으로 커밋하지 않고, 변경을 작업 트리에 둔 채 보고합니다(2026-12-03 사용자 지시). 지시를 받으면 위 규칙대로 커밋을 나눠 만듭니다. PR 본문에는 변경 내용, 관련 문서 항목(S-xx, D-xx 등), 검증 방법과 결과를 적습니다.
- 머지하기 직전에 아래 두 조건을 직접 확인하고, 둘 다 만족할 때만 머지합니다.
  - CI: `gh pr checks`에서 GitHub Actions의 `Build and test`(`docs/05-tech-stack.md` 16절)가 통과해야 합니다. 실패했거나 진행 중이면 머지하지 않습니다. 이 체크가 없으면 통과로 보지 않고 사용자에게 묻습니다.
  - 리뷰: Claude 리뷰(`Claude code review`, `docs/05-tech-stack.md` 16.1절)의 종합 코멘트가 PR의 최신 커밋을 리뷰했고 판정이 "머지 가능"이어야 합니다. 판정이 "머지 불가"(유효한 P1·P2가 있음)이면 머지하지 않습니다. 판정이 "판정 보류"이거나, 리뷰 job이 실패·취소되었거나, 리뷰한 커밋이 최신 커밋과 다르면 사용자에게 묻습니다. P3만 남아 있으면 머지할 수 있습니다.
- 머지는 merge commit(`gh pr merge --merge`)으로만 합니다. squash merge는 과제가 금지한 squash에 해당하고, rebase merge는 커밋을 다시 만들어 해시를 바꾸므로 `docs/07-ai-review-log.md`에 적은 커밋 해시가 `main`에서 맞지 않게 됩니다.
- squash, fixup·autosquash, force push로 이력을 다시 쓰지 않습니다. 리뷰나 CI 실패를 반영한 수정과 AI가 낸 결과를 고친 작업도 같은 PR에 별도 커밋으로 추가합니다.

## 테스트

이 저장소에서는 아래 규칙이 사용자 전역 지침보다 우선합니다. 제출물의 "AI 도구 목록"에 테스트 단계를 기록해야 하기 때문입니다.

- 기능을 구현하거나 고친 뒤에는 관련 테스트를 실행하고 결과를 확인합니다.
- 과제 정의서 §2의 샘플 14건은 원문 JSON 그대로 테스트 픽스처로 사용합니다.
- 테스트는 Kotest로 작성하고 JUnit Jupiter 테스트 클래스는 만들지 않습니다. 단위 테스트는 `DescribeSpec`으로 쓰고 Spring 컨텍스트를 띄우지 않습니다. 통합 테스트는 `BehaviorSpec`으로 쓰고 `@SpringBootTest`, Testcontainers 설정 `@Import`, `@ApplyExtension(SpringExtension::class)`를 붙입니다.
- 테스트 클래스와 파일 이름은 Kotest 스타일(`DescribeSpec`, `BehaviorSpec`)과 상관없이 `<대상>Test`로 짓습니다(예: `RevenueIngestApiTest`).
- Testcontainers의 `@Testcontainers`/`@Container`는 JUnit Jupiter 확장이라 Kotest에서 동작하지 않으므로 쓰지 않습니다. 컨테이너는 `@TestConfiguration`의 `@Bean @ServiceConnection`으로 등록합니다.
- 무작위 테스트 데이터가 필요하면 Kotest Arb(`kotest-property`)를 씁니다.
- 동시성처럼 실행 순서에 따라 결과가 달라지는 보장을 확인하는 테스트는, 그 보장을 만드는 코드를 일부러 빼고 돌려서 테스트가 실패하는지 확인합니다. 실패하지 않으면 테스트가 보장을 검증하지 못하는 것이므로 보강합니다.
- `bootRun`과 테스트는 `local` 프로파일로 실행되어, `db/seed`의 샘플 사업장이 함께 들어갑니다. 운영 마이그레이션 위치(`db/migration`)에는 샘플 데이터를 넣지 않습니다.
- `BehaviorSpec`의 `given`·`when` 본문은 테스트 트랜잭션 밖에서 실행되어 롤백되지 않습니다. 통합 테스트의 데이터 격리는 트랜잭션 롤백에 기대지 않습니다(`docs/05-tech-stack.md` 10.1절).

## AI 활용 기록

- 사용자가 AI 결과를 고치거나 버리면, 무엇을 왜 바꿨는지 `docs/07-ai-review-log.md`에 바로 추가합니다.
- 새로운 단계(설계, 구현, 테스트, 리뷰)에서 사용한 도구와 모델은 `docs/06-submission-and-ai-usage.md`의 도구 목록에 추가합니다.
- 문서와 기록에는 과제와 무관한 개인 정보, 다른 프로젝트 이름, 로컬 절대 경로를 넣지 않습니다.
- 저장소는 공개 저장소입니다(2026-12-03 전환). 과제를 낸 회사를 특정할 수 있는 정보(회사명, 서비스명, 과제 원문 링크)는 코드, 문서, 커밋 메시지, 브랜치 이름, PR 제목과 본문 어디에도 쓰지 않습니다.

## 문서 작성

- 문서는 한국어로 작성하고, 파일 이름은 `docs/NN-kebab-case.md` 형식을 따릅니다.
- 문서 맨 위에는 상태(초안, 결정 등)와 날짜를 적습니다.
- 과제 정의서의 내용을 인용할 때는 절 번호(§1, §2.1 등)를 함께 적고, 추론한 내용은 "추론:"으로 표시합니다.
