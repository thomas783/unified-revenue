# 통합 매출 적재 및 당일 첫 매출 알림

카드(신한·KB국민·현대·BC), 배달앱(배달의민족·쿠팡이츠·요기요), 네이버 스마트스토어 매출을 하나의 표준 포맷으로 받아 API로 단일 테이블에 적재하는 과제입니다. 적재한 데이터를 기준으로 사업장·영업일마다 "오늘 첫 매출" 알림을 콘솔에 정확히 1회 출력하고, 매출마다 입금예정일을 계산합니다.

## 현재 상태 (2026-12-04)

- 프로젝트 골격(Gradle 프로젝트, `compose.yaml`, 스모크 테스트, GitHub Actions CI)을 추가했습니다. 첫 Flyway 마이그레이션(스키마, 2026·2027년 공휴일)도 추가했습니다. 적재 API(`POST /api/v1/revenues`)를 추가했습니다. 알림 대기 행을 콘솔에 출력하는 디스패처도 추가했습니다. 입금예정일(+2 영업일)을 채우는 보강 스케줄러도 추가했습니다. 승인과 취소를 나눠 담던 두 테이블은 `revenue` 한 테이블로 합쳤습니다([docs/ERD](./docs/ERD.md) E-7). 제출 전까지 배포한 적이 없으므로 마이그레이션 네 개(V1~V4)는 `V1__create_schema.sql` 하나로 합쳤습니다. 공휴일이 적재되지 않은 연도를 기다리는 처리(WAITING_CALENDAR)는 뺐습니다([docs/ERD](./docs/ERD.md) E-11).
- 기술 스택([docs/TECH_STACK.md](./docs/TECH_STACK.md))과 설계 쟁점([docs/DESIGN_DECISIONS](./docs/DESIGN_DECISIONS.md))은 대부분 정했습니다. 스펙 해석([docs/SPEC_DECISIONS](./docs/SPEC_DECISIONS.md))은 현업 답변을 받은 뒤 남은 항목까지 결정했고, 주요 선택과 이유는 아래 "핵심 설계 요약" 절에 있습니다.

## 기술 스택

| 영역 | 사용 기술 |
|---|---|
| 언어와 런타임 | Kotlin 2.4.21, JDK 21 |
| 프레임워크 | Spring Boot 4.2.0, Spring Data JPA(Hibernate 7.4) |
| DB와 스키마 | PostgreSQL 18(`postgres:18.7`), Flyway, `ddl-auto=validate` |
| 빌드 | Gradle 9.9.3(Kotlin DSL, wrapper 포함) |
| 테스트 | Kotest 6.2.7(단위 `DescribeSpec`, 통합 `BehaviorSpec`), Kotest Arb, Testcontainers |
| 부하 테스트 | k6 2.4.0(Docker 이미지) |
| 관측성 | Micrometer, Prometheus 3.13.5 |
| CI | GitHub Actions(PR과 `main` 푸시마다 `./gradlew build`) |

각 기술을 고른 근거와 고정한 버전은 [docs/TECH_STACK.md](./docs/TECH_STACK.md)에 있습니다.

## 빌드와 실행

### 사전 준비

| 필요한 것 | 용도 | 비고 |
|---|---|---|
| Docker Desktop(또는 Docker Engine과 Docker Compose 2.2.0 이상) | 로컬 실행 시 PostgreSQL·Prometheus, 테스트 시 Testcontainers, 부하 테스트 시 k6 | 명령을 실행하기 전에 Docker 데몬이 켜져 있어야 합니다. |
| JDK 17 이상 | Gradle wrapper 실행 | 빌드와 테스트는 Gradle 툴체인이 고정한 JDK 21로 실행합니다. 로컬에 JDK 21이 없으면 Gradle이 내려받습니다. |

Gradle, PostgreSQL, Prometheus, k6는 따로 설치하지 않아도 됩니다.

### 빌드

```bash
./gradlew build
```

컴파일과 전체 테스트를 실행합니다. CI도 같은 명령을 씁니다.

### 실행

```bash
./gradlew bootRun
```

- Spring Boot의 Docker Compose 지원이 `compose.yaml`의 PostgreSQL과 Prometheus 컨테이너를 띄우고, DB 접속 정보를 애플리케이션에 자동으로 연결합니다.
- 애플리케이션이 시작할 때 Flyway가 `src/main/resources/db/migration`의 마이그레이션(스키마와 공휴일)을 적용하고, Hibernate가 엔티티와 스키마가 맞는지 검증합니다(`ddl-auto=validate`).
- 2026-12-04에 마이그레이션 네 개를 하나로 합쳤습니다. 그 전에 `bootRun`으로 만든 로컬 DB는 Flyway 검증에 실패하므로, `docker compose down -v`로 볼륨까지 지운 뒤 다시 실행합니다. 이때 로컬 DB의 데이터도 함께 지워집니다.
- `bootRun`은 `local` 프로파일로 실행됩니다. 이 프로파일에서는 `src/main/resources/db/seed`의 과제 샘플 사업장(상호명 세 건)도 함께 넣습니다. 운영에는 사업장 테이블이 이미 채워져 있다고 가정하므로, 샘플 데이터는 운영 마이그레이션 위치에 두지 않았습니다([docs/ERD](./docs/ERD.md) E-6).
- 주기 작업은 로그로 확인합니다. 입금예정일 보강 스케줄러는 행을 처리한 주기마다 `Enriched deposit dates: rows=N` 로그를 남깁니다. 알림 디스패처의 주기 조회는 커밋 직후 출력이 놓친 행을 출력했을 때만 로그를 남기고, 평소에는 커밋 직후 출력이 바로 콘솔에 알림을 씁니다.
- 과제 샘플은 영업일이 2026-11-26과 11-27이라, 그대로 보내면 매출만 저장되고 첫 매출 알림은 나오지 않습니다([docs/SPEC_DECISIONS](./docs/SPEC_DECISIONS.md) S-02). 알림을 보려면 `business_date`와 `transacted_at`을 오늘 날짜로 바꿔 보냅니다.
- 시간대는 모두 KST입니다. 애플리케이션은 시작할 때 JVM 기본 시간대를 `Asia/Seoul`로 바꾸고, PostgreSQL 컨테이너도 `timezone=Asia/Seoul`로 뜹니다([docs/DESIGN_DECISIONS](./docs/DESIGN_DECISIONS.md) D-09).
- DB에 직접 접속하려면 `docker compose exec postgres psql -U revenue -d revenue`를 실행합니다. PostgreSQL의 호스트 포트는 실행할 때마다 임의로 정해집니다.
- 애플리케이션을 멈추면(`Ctrl+C`) 컨테이너도 멈춥니다(`docker compose stop`). 컨테이너까지 지우려면 `docker compose down`을 실행합니다.

| 주소 | 내용 |
|---|---|
| http://localhost:8080 | 애플리케이션. API는 아래 "API" 절에 있습니다. |
| http://localhost:8080/actuator/health | 상태 확인 |
| http://localhost:8080/actuator/prometheus | Micrometer 지표(Prometheus 형식) |
| http://localhost:9090 | Prometheus. `prometheus/prometheus.yml` 설정에 따라 `/actuator/prometheus`에서 애플리케이션 지표를 5초 간격으로 수집합니다. |

## 핵심 설계 요약

과제 정의서와 샘플만으로 정할 수 없었던 부분은 현업 담당자에게 질문했습니다. 답변은 "알림 지연은 4장의 '적재 완료부터 콘솔 출력까지 p95 10초 이내'를 기준으로 보고, 그 밖에는 별도 조건이 없으니 필요한 가정을 두고 진행하라"는 것이었습니다. 이 답변에 따라 아래처럼 정했습니다. 근거 열의 S-NN은 [docs/SPEC_DECISIONS](./docs/SPEC_DECISIONS.md), D-NN은 [docs/DESIGN_DECISIONS](./docs/DESIGN_DECISIONS.md), E-NN은 [docs/ERD](./docs/ERD.md)의 항목이고, 선택지와 트레이드오프는 각 문서에 있습니다.

| 항목 | 선택 | 이유 | 근거 |
|---|---|---|---|
| 알림 지연 기준 | §4의 "적재 완료 → 콘솔 출력 p95 10초". 적재 완료는 원본 행을 커밋한 시점 | 현업 답변이 §4를 기준으로 삼았고, 느린 입금예정일 계산을 이 구간 밖에 둘 수 있습니다. | S-01 |
| 쓰기 경로 | 원본 행을 입금예정일 없이 먼저 커밋하고, 입금예정일은 별도 스케줄러가 채움 | 느린 저장 작업이 알림 지연에 더해지지 않습니다. | D-01 |
| 중복 판단 | `revenue`의 (source, source_txn_id, status) 유일 제약. 같은 키를 승인과 취소마다 따로 봄 | 출처 안의 고유성만 가정하는 가장 단순한 키이고, 인스턴스가 여러 개여도 DB가 중복을 막습니다. | S-09, D-03, E-9 |
| 영속성 | 모든 테이블을 JPA 엔티티로 매핑하고(앱이 뜰 때 `ddl-auto=validate`로 검증), 알림 출력과 입금예정일 보강은 Spring Data JPA(`SKIP LOCKED` 잠금, 배치 UPDATE)로 처리. 적재의 여러 행 `INSERT … ON CONFLICT DO NOTHING RETURNING`, 원문 jsonb 비교, 알림 후보 선택(`DISTINCT ON`)만 `JdbcTemplate` SQL | 레코드 하나가 요청 전체를 실패시키지 않게 하고 레코드마다 CREATED와 DUPLICATE를 가르려면 충돌 처리 INSERT가 돌려주는 행이 필요한데, JPA에는 이 기능이 없습니다. | D-03 |
| 취소 | 승인과 취소를 `revenue` 한 테이블에 `status`가 다른 행으로 쌓고 (source, source_txn_id)로 연결. 같은 키의 취소가 있으면 취소된 거래이고, 취소가 먼저 온 거래는 승인이 늦게 와도 알리지 않음 | 적재가 INSERT만으로 끝나 여러 인스턴스에서도 행 잠금 경합이 없고, 도착 순서와 상관없이 두 레코드의 원문이 남습니다. 처음에는 취소 테이블을 따로 두었으나, 컬럼이 거의 같고 취소에만 있는 속성이 없어 합쳤습니다. | S-10, S-12, E-7 |
| 같은 키의 다른 내용 | 같은 키, 같은 종류인데 내용이 다른 재전송은 저장하지 않고 응답, 로그, 지표로 드러냄 | 드물게 일어나는 이상이라 단순하게 처리합니다. 이 경우의 원문은 남지 않습니다. | E-8 |
| 지원하는 상태 | 표준 `status`는 APPROVED와 CANCELED만 받음. 그 밖의 값은 그 레코드만 INVALID | 의미를 모르는 상태를 추측해 저장하지 않습니다. 원천의 세부 상태는 원문에 남습니다. | E-10 |
| 첫 매출 판정 | 시스템에 먼저 저장된 승인 건. 영업일이 오늘(KST)이고 금액이 0보다 큰 건만 대상, 네이버 배송비 라인은 제외. 이미 알린 거래가 취소돼도 다시 알리지 않음 | 출력한 알림은 고칠 수 없으므로 더 이른 거래를 기다리지 않고, "오늘 첫 매출"이라는 문구와 동작을 맞춥니다. | S-02, S-03, S-11, S-12 |
| 알림 정확히 1회 | 사업장·영업일 유일 제약을 둔 알림 대기 행(트랜잭셔널 아웃박스)을 매출과 같은 트랜잭션에 저장 | 누락과 중복을 모두 막아야 합니다. 출력 직후 기록하기 전에 프로세스가 멈추는 구간에서만 다시 출력될 수 있습니다. | D-02 |
| 입금예정일 | business_date 다음 날부터 주말과 관공서 공휴일을 뺀 두 번째 영업일. 취소 행도 같은 규칙(차감 예정일). 채널이 준 정산일은 원문으로만 보존. 공휴일 테이블에 없는 평일은 영업일로 셈. 다음 연도 공휴일은 연말 전에 넣음 | 알림 단위와 같은 날짜 하나로 계산하고, 정의서의 "+2 영업일" 규칙을 그대로 따릅니다. 공휴일 적재를 잊은 경우만을 위한 대기 상태는 이 과제에 과하다고 보고 뺐습니다. 그래서 적재를 잊은 연도는 주말만 빼고 계산되고, 이를 알리는 신호가 없습니다. | S-05~S-08, E-11 |
| 상호명 | 운영에는 사업장 테이블이 이미 있다고 가정. 이 저장소에서는 같은 역할의 테이블과 샘플 상호명으로 재현. 테이블에 없는 사업장은 "사업장 1001" 같은 대체 문구로 출력 | 카드와 네이버 레코드에는 상호명이 없습니다. | S-13 |
| 알림 문구 | 제목과 본문 두 줄, "오늘도 힘내세요!" 포함, 시각은 KST HH:mm, 채널 이름은 코드의 표에서 가져옴(KB·현대·BC 카드 이름은 가정), 네이버의 00:00은 그대로 출력 | 정의서 템플릿을 그대로 따르고, 받은 값을 보정하지 않습니다. | S-04, S-14, S-15 |
| 금액 | amount를 그대로 저장하고 알림에 사용 | 원문을 보존합니다. 채널별 구성식은 추론이어서 검증이나 재계산에 쓰지 않습니다. | S-18 |
| 민감 필드 | card_number는 저장하지 않음. 승인번호와 가맹점번호는 저장하되 로그·콘솔·오류 메시지에 출력하지 않음 | 알림, 중복 판단, 입금예정일 어디에도 card_number가 필요하지 않습니다. | D-10 |
| 규모 | 무상태 인스턴스 여러 개와 PostgreSQL 하나, 하루 수백만 건 기준. 주기 작업은 `FOR UPDATE SKIP LOCKED`로 나눠 처리. 파티셔닝은 아직 하지 않음(확장 방안은 [docs/ERD](./docs/ERD.md) 6절과 E-4). 메시지 큐 없이 커밋 직후 리스너와 주기 조회로 알림 출력 | 정확성이 인스턴스가 하나라는 가정에 기대지 않게 합니다. | D-07, E-4 |
| 시간대 | JVM, DB, Clock 모두 Asia/Seoul. 시각 컬럼은 timestamptz | "오늘"과 영업일 판정이 실행 환경에 따라 달라지지 않습니다. | D-09 |
| 범위 밖 | 만나서결제와 카드 승인의 이중 적재 | 두 레코드의 ID가 달라 추정 매칭이 필요하고, 오탐 위험이 큽니다. | S-11 |

## 한계와 후속 작업

- 공휴일 목록은 지금 Flyway 마이그레이션에 직접 넣습니다(2026·2027년). 다음 연도 목록을 연말 전에 넣지 않으면 그 연도의 입금예정일이 주말만 빼고 계산되고, 이를 알리는 신호가 없습니다. 연중에 새로 지정되는 임시공휴일도 파일을 추가하기 전까지는 반영되지 않습니다. 후속 작업으로 공휴일 API(후보: 공공데이터포털의 한국천문연구원 특일 정보)를 주기적으로 호출해 `holiday` 테이블을 채우는 작업으로 바꿔야 합니다. 정해야 할 것은 [docs/ERD](./docs/ERD.md) 3.5절에 있습니다.

- 알림은 콘솔 출력입니다. 출력한 직후 기록을 커밋하기 전에 프로세스가 멈추면 같은 알림이 한 번 더 출력될 수 있습니다(최소 한 번). 실무처럼 메일이나 푸시를 외부 알림 서버로 보내게 되면, 알림 대기 행을 점유, 발송, 완료의 짧은 트랜잭션으로 나누고 발송 요청에 멱등 키를 실어야 합니다. 출력 인터페이스는 이미 알림 대기 행 id를 멱등 키로 넘기고 있습니다. 설계는 [docs/DESIGN_DECISIONS](./docs/DESIGN_DECISIONS.md) D-02의 후속 작업에 있습니다.

## API

`POST /api/v1/revenues` 하나가 과제 정의서 §2의 표준 포맷 매출 레코드(승인과 취소)를 JSON 배열로 받습니다. 한 요청에 1,000건까지 보낼 수 있고, 채널이 섞여도 됩니다. 응답은 200이고 레코드마다 CREATED, DUPLICATE, CONFLICT, INVALID 가운데 하나를 돌려줍니다. 잘못된 레코드는 그 건만 INVALID가 되고 나머지는 저장합니다.

```bash
curl -X POST http://localhost:8080/api/v1/revenues \
  -H 'Content-Type: application/json' \
  -d '[{"business_id": 1001, "revenue_type": "CARD", "source": "SHINHAN", "source_txn_id": "50001",
        "status": "APPROVED", "amount": 15000, "transacted_at": "2026-11-27T09:14:05+09:00",
        "business_date": "2026-11-27", "card_number": "…"}]'
```

```json
{
  "summary": {"created": 1, "duplicate": 0, "conflict": 0, "invalid": 0},
  "results": [{"index": 0, "source": "SHINHAN", "source_txn_id": "50001", "result": "CREATED", "reason": null}]
}
```

검증 규칙, 결과별 뜻, 오류 응답(400, 503), 재시도와 멱등성은 [docs/API.md](./docs/API.md)에 있습니다.

## 지표 확인

`./gradlew bootRun`으로 띄우면 http://localhost:8080/actuator/prometheus 에서 Micrometer 지표를 Prometheus 형식으로 볼 수 있고, 함께 뜬 Prometheus(http://localhost:9090)가 이 주소를 5초마다 수집합니다. 채널별 적재 건수는 `revenue_ingest_records_total`, 알림 출력 건수는 `first_sale_notifications_printed_total`, 알림 지연은 `first_sale_notification_latency_seconds`로 봅니다. 전체 지표 목록, 지연을 재는 방법, 운영 로그는 [docs/MONITORING.md](./docs/MONITORING.md)에 있습니다.

## 테스트

```bash
./gradlew test
```

- 단위 테스트는 Kotest `DescribeSpec`, 통합 테스트는 Kotest `BehaviorSpec`으로 작성합니다. 입력 규칙처럼 경우가 많은 검사는 `withData`로 경우마다 테스트를 하나씩 만듭니다. 동시성 시나리오는 `support/Concurrency.kt`의 `runConcurrently`로 스레드를 한꺼번에 출발시킵니다.
- 통합 테스트는 Testcontainers로 `postgres:18.7` 컨테이너를 `timezone=Asia/Seoul`로 띄우므로 Docker가 켜져 있어야 합니다. 테스트 JVM은 `-Duser.timezone=Asia/Seoul`로 실행합니다.
- 테스트도 `local` 프로파일로 실행되어 샘플 사업장이 들어갑니다.
- 테스트에서는 주기 작업(알림 주기 조회, 입금예정일 보강)을 모두 끕니다(`src/test/resources/config/application.yaml`의 `scheduling.enabled: false`). 주기 작업이 테스트가 만든 행을 동시에 바꾸면 결과가 실행 순서에 따라 달라지기 때문입니다. 주기 작업의 동작은 테스트가 그 메서드를 직접 호출해 시험하고, `ApplicationSmokeTest`가 등록된 주기 작업이 없는지 확인합니다.
- 단위 테스트: `RevenueRecordParserTest`(전략 등록 검사, 검사 단계의 순서, INVALID 응답의 식별자, revenue_type별 채널 상세, `card_number` 제거), `CommonFieldsParserTest`(공통 필드 8개마다 없음·타입·형식·연도 범위, 받는 값의 경계), `StorageConstraintsTest`(코드 포인트 길이, 서로게이트 짝, 중첩 값의 저장 불가 문자), `ConsoleNotificationOutputTest`(표준 출력), 채널 전략 3종(`CardFieldsParserTest`, `DeliveryAppFieldsParserTest`, `OnlineShoppingFieldsParserTest`: 배송비 라인 판단), `RecordKeyTest`(저장 순서를 정하는 키 정렬), `RevenueRecordTest`(`revenueType` 파생, `toString`이 원문 값을 숨기는지), `ChannelDetailTest`(첫 매출 알림 대상 여부), `IngestResponseTest`(결과별 건수), `RevenueIngestExceptionHandlerTest`(400·503 응답), `FirstSaleNotificationPayloadTest`(알림 문구 재료, 두 줄 출력 문구, 대체 상호명), `ChannelNameTest`(source별 채널 이름, 모르는 source), `BusinessDayCalendarTest`(+2 영업일 계산, 12월 25일과 연말, 공휴일이 적재되지 않은 연도는 주말만 뺌)
- 통합 테스트: `ApplicationSmokeTest`(컨텍스트, 시간대, actuator), `SchemaTest`(마이그레이션, 제약, 인덱스), `RevenueIngestWriterTest`(동시 실행 제한이 트랜잭션 바깥에서 걸리는지), `DepositDateEnricherTest`(입금예정일과 차감 예정일, 공휴일이 적재되지 않은 연도, 여러 스레드가 행을 나눠 처리, 상태별 지표), `DepositDateSchedulerTest`(묶음을 이어 처리, 한 주기 상한, 중간 묶음 실패 뒤 다음 주기 재처리, 꺼진 스케줄러), `RevenueIngestRepositoryTest`(새로 들어간 키만 돌려주는지, jsonb 원문 비교), `FirstSaleNotificationInsertRepositoryTest`(취소가 있는 승인과 이미 행이 있는 사업장·영업일의 알림 대기 행 생략, 배열 순서상 첫 승인에 취소가 있으면 다음 승인 선택, 알림 대기 행을 넣는 리스너를 트랜잭션 밖에서 부르면 실패), `FirstSaleNotificationPayloadFactoryTest`(사업장 테이블의 상호명과 대체 문구), `FirstSaleNotificationDispatcherTest`(커밋 직후 출력, 리스너가 놓친 행을 주기 조회가 출력, 여러 스레드가 같은 행을 잡아도 한 번만 출력, 500행을 넘을 때 다음 묶음 조회, 문구 재료가 깨진 행), `RevenueIngestApiTest`(샘플 14건 적재, 중복·충돌·INVALID, 같은 요청 안의 충돌, 승인과 취소가 함께 온 경우, 취소가 먼저 온 경우, 알림 대기 행, DB 제약 위반 레코드의 부분 실패, 빈 배열·JSON 문법 오류, 잠금 충돌 재시도와 503, 뒤쪽 SQL이 실패하면 앞서 넣은 행도 롤백되는지, 여러 스레드 동시 적재)
- `RevenueIngestApiTest`는 Clock을 2026-11-27로 고정해 샘플의 영업일을 "오늘"로 만듭니다. 동시 적재 시나리오는 행마다 잠깐 쉬는 테스트 전용 트리거로 요청끼리 INSERT가 반드시 겹치게 해서, 키 순서 고정이 빠지면 데드락 재시도가 생겨 실패하게 했습니다. 잠금 충돌 시나리오는 revenue INSERT 문이 처음 몇 번만 데드락 오류(`40P01`)를 내는 테스트 전용 트리거로 재시도와 503을 확인합니다.
- 과제 정의서 §2의 샘플 14건은 원문 JSON 그대로 테스트 픽스처로 씁니다.
- 테스트 클래스 이름은 `<대상>Test`로 짓습니다. 하나만 실행하려면 `./gradlew test --tests '*RevenueIngestApiTest*'`처럼 필터를 줍니다.

## 부하 테스트

k6를 설치하지 않고 Docker 이미지로 실행합니다. 스크립트는 적재 처리량용 [`load-test/ingest.js`](./load-test/ingest.js)와 첫 매출 알림 지연용 [`load-test/first-sale-latency.js`](./load-test/first-sale-latency.js)이고, 측정 조건, 결과, 다시 재는 방법은 [docs/LOAD_TEST](./docs/LOAD_TEST.md)에 있습니다.

적재 API를 단일 인스턴스로 띄워 잰 결과입니다(2026-12-04, 노트북 한 대의 Docker VM).

| 항목 | 결과 |
|---|---|
| 처리량 상한 | 레코드를 100건 이상 묶어 보내면 초당 약 85,000~93,000건, 한 건씩 보내면 초당 약 10,000건 |
| 지연을 낮게 유지하며 버틴 속도 | 초당 40,000건(테이블 2,000만~3,000만 행, p95 42~134ms, 실패 0건) |
| 하루 환산 | 초당 40,000건 기준 약 34.6억 건. 실제 한계는 처리량보다 저장 공간과 인덱스 크기(이 속도면 `revenue`만 하루 약 2.6TB) |
| 병목 | DB 쓰기 경로(WAL, 커밋 fsync, 인덱스). 연결 풀을 10개에서 20개로 늘려도 상한이 같음 |
| 입금예정일 보강 | 인스턴스 하나가 초당 약 16,800행. 보강을 일부러 1초씩 늦춰(느린 저장 재현) 220만 행이 밀려도 알림 p95는 7.6ms → 8.3ms로 그대로 |
| 적재 완료 → 콘솔 출력 p95 | 배경 적재 초당 40,000건에 새 첫 매출 초당 100~1,000건일 때 43~256ms(목표 10초). 사업장 30만 곳의 첫 매출이 몇 초 사이에 몰린 첨두에서는 30~37초로 목표를 넘음. 디스패처가 적재와 같은 연결 풀을 써서 출력이 밀렸기 때문. 적재 동시 실행을 8로 제한한 뒤 정상 상태 p95는 3.4ms, 첨두는 28초. 첨두는 단일 인스턴스의 용량 한계로 두기로 함([docs/LOAD_TEST](./docs/LOAD_TEST.md) 7.6절) |
| JPA 전환(알림 출력, 입금예정일 보강) | 같은 환경에서 전환 전후를 나란히 잼. 정상 상태 알림 p95 7.9ms → 8.9ms, 보강 초당 12,242행 → 11,010행, 첨두 뒤 초당 출력 11,289건 → 8,749건([docs/LOAD_TEST](./docs/LOAD_TEST.md) 9절) |

- 애플리케이션, PostgreSQL, k6를 같은 Docker 네트워크의 컨테이너로 띄워 잽니다. k6에서 호스트의 애플리케이션에 `host.docker.internal`로 접속하면 Docker Desktop 네트워크 프록시 때문에 결과가 흔들립니다.
- 과제가 요구하는 "적재 완료 → 콘솔 출력" 지연은 k6의 HTTP 지연이 아니라 DB에 남긴 시각(`printed_at − created_at`)으로 잽니다([docs/LOAD_TEST](./docs/LOAD_TEST.md) 7절).

## 저장소 구조

```text
.
├── .github/workflows/
│   ├── ci.yml                 # CI: ./gradlew build
│   └── claude-review.yml      # PR 자동 리뷰(Claude)
├── CLAUDE.md                  # 과제 전용 AI 에이전트 지침
├── README.md
├── docs/                      # 주제별 위키(목록은 docs/README.md)
├── build.gradle.kts
├── settings.gradle.kts
├── gradlew, gradle/wrapper/   # Gradle wrapper 9.9.3
├── compose.yaml               # postgres:18.7, prom/prometheus:v3.13.5
├── prometheus/prometheus.yml  # Prometheus 수집 설정
├── load-test/                 # k6 부하 테스트 스크립트
└── src/
    ├── main/kotlin/com/assignment/revenue/  # RevenueApplication.kt와 기능 패키지
    │   ├── revenue/           # 매출 레코드와 그 유스케이스: api, application, domain, persistence
    │   │   ├── application/ingest/   # 적재: 검증, 채널별 전략, 저장과 재시도
    │   │   └── application/deposit/  # 입금예정일 보강
    │   ├── notification/      # 첫 매출 알림 대기 행 생성과 출력: application, domain, persistence
    │   ├── calendar/          # 영업일 달력: 공휴일 엔티티·리포지토리와 영업일 계산
    │   ├── business/          # 사업장(상호명) 엔티티와 리포지토리
    │   ├── common/            # 공용 상수: 시간대(KST), 지표 이름과 태그 키
    │   └── config/            # 스프링 설정: Clock, 스케줄링, 비동기 실행, 동시 실행 제한
    ├── main/resources/        # application.yaml, application-local.yaml
    ├── main/resources/db/migration/  # Flyway 마이그레이션 = 스키마의 실행 원본(V1: 스키마와 2026·2027년 공휴일)
    ├── main/resources/db/seed/       # 로컬·테스트 전용 샘플 사업장
    ├── test/kotlin/           # Kotest 스펙
    └── test/resources/fixtures/sample/  # §2 샘플 JSON 픽스처(소절별 원문)
```

## 문서

주제별 설명은 `docs/` 아래 위키에 있습니다. 각 문서의 내용과 권장 읽기 순서는 색인 [docs/README.md](./docs/README.md)에 있습니다.

- 과제와 요구사항 해석: [SPEC_DECISIONS.md](./docs/SPEC_DECISIONS.md), [DOMAIN_NOTES.md](./docs/DOMAIN_NOTES.md)
- 설계와 구현: [TECH_STACK.md](./docs/TECH_STACK.md), [ARCHITECTURE.md](./docs/ARCHITECTURE.md), [API.md](./docs/API.md), [MONITORING.md](./docs/MONITORING.md), [DESIGN_DECISIONS.md](./docs/DESIGN_DECISIONS.md), [ERD.md](./docs/ERD.md), [LOAD_TEST.md](./docs/LOAD_TEST.md)
- AI 활용: [AI_REVIEW_LOG.md](./docs/AI_REVIEW_LOG.md)

## 작업 방식

- 모든 변경은 브랜치에서 원자적인 커밋으로 나누고, PR을 거쳐 `main`에 merge commit으로 반영합니다. PR은 GitHub Actions CI(`./gradlew build`)가 통과해야 머지합니다. 커밋을 하나로 합치거나(squash) 이력을 다시 쓰지 않습니다. 규칙은 [CLAUDE.md](./CLAUDE.md)의 "Git 워크플로와 저장소 위생" 절에 있습니다.
- AI 도구는 Claude Code를 사용합니다.

## AI 결과 검토

AI가 낸 결과를 고치거나 버린 기록은 [docs/AI_REVIEW_LOG.md](./docs/AI_REVIEW_LOG.md)에 쌓고 있습니다. [docs/AI_REVIEW_LOG](./docs/AI_REVIEW_LOG.md)의 결정 07-1에 따라, 제출 전에 이 절에 전 항목의 요약 표(번호, 요약, 처리, 검출 주체)를 두고 상세 내용은 docs/AI_REVIEW_LOG.md로 링크합니다.
