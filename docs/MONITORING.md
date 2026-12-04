# 지표와 로그

> 상태: 결정 (2026-12-04 작성, 2026-12-05 개정). 애플리케이션이 내보내는 Micrometer 지표, 첫 매출 알림 지연을 재는 방법, 운영 로그, 계측하지 않는 값, 로컬에서 확인하는 방법을 정리합니다.

과제 정의서 §4는 채널별 적재 건수와 알림 출력 건수를 확인할 수 있어야 하고, 적재 완료부터 콘솔 출력까지의 p95가 10초 이내여야 한다고 요구합니다. 이 프로젝트에서 채널은 revenue_type 3개(`CARD`, `DELIVERY_APP`, `ONLINE_SHOPPING`)입니다([SPEC_DECISIONS.md](SPEC_DECISIONS.md) S-16). 무엇을 어떻게 셀지 정한 근거는 [DESIGN_DECISIONS.md](DESIGN_DECISIONS.md) D-06에 있습니다.

## 지표

애플리케이션이 직접 만드는 지표는 아래 8개이고, 이름과 태그 키는 코드의 `common/Metrics.kt`(`MetricNames`, `MetricTags`)에 모여 있습니다. Micrometer 이름의 점은 Prometheus에서 밑줄이 되고, 카운터 이름에는 `_total`, 타이머 이름에는 `_seconds`가 붙습니다.

| Micrometer 이름 | Prometheus 이름 | 태그 | 뜻 |
|---|---|---|---|
| `revenue.ingest.records` | `revenue_ingest_records_total` | `revenue_type`, `result` | 적재 API가 처리한 레코드 수 |
| `revenue.ingest.retries` | `revenue_ingest_retries_total` | 없음 | 잠금 충돌로 저장이 실패한 횟수. 시도마다 세므로 마지막 실패도 들어갑니다(세 번 모두 실패하면 3이 늘고 503으로 응답) |
| `first.sale.notifications.enqueued` | `first_sale_notifications_enqueued_total` | 없음 | 커밋된 알림 대기 행 수 |
| `first.sale.notifications.skipped` | `first_sale_notifications_skipped_total` | `reason` | 새로 저장된 승인 가운데 첫 매출 알림 후보에서 뺀 수 |
| `first.sale.notifications.printed` | `first_sale_notifications_printed_total` | `revenue_type` | 콘솔에 출력한 첫 매출 알림 수 |
| `first.sale.notification.latency` | `first_sale_notification_latency_seconds` | 없음 | 매출 저장부터 콘솔 출력까지의 지연(타이머). 과제 §4의 공식 지표입니다. |
| `first.sale.notification.latency.from.received` | `first_sale_notification_latency_from_received_seconds` | 없음 | 요청 수신부터 콘솔 출력까지의 지연(타이머). 보조 지표입니다. |
| `deposit.dates.calculated` | `deposit_dates_calculated_total` | `status` | 입금예정일 보강이 처리한 행 수 |

태그 값은 다음과 같습니다.

- `revenue_type`은 `CARD`, `DELIVERY_APP`, `ONLINE_SHOPPING`입니다. `revenue.ingest.records`에서 INVALID 레코드는 언제나 `UNKNOWN`입니다. 검증에 실패한 레코드에는 revenue_type을 붙이지 않기 때문입니다.
- `revenue.ingest.records`의 `result`는 `created`, `duplicate`, `conflict`, `invalid`입니다. 적재 API 응답의 결과를 소문자로 쓴 값입니다([API.md](API.md)).
- `deposit.dates.calculated`의 `status`는 처리한 `revenue` 행의 `status`로, `APPROVED`나 `CANCELED`입니다.
- `first.sale.notifications.skipped`의 `reason`은 `non_positive_amount`(금액이 0 이하), `not_today`(영업일이 오늘이 아님), `not_eligible`(네이버 배송비 라인처럼 채널 필드로 보아 대상이 아님)입니다. 여러 이유에 걸리면 이 순서로 앞의 것 하나만 셉니다([SPEC_DECISIONS.md](SPEC_DECISIONS.md) S-02, S-11).

지표마다 알아 둘 점은 다음과 같습니다.

- `revenue.ingest.records`는 요청 처리가 끝난 뒤 셉니다. 400이나 503으로 요청 전체가 거부되면 그 요청의 레코드는 세지 않습니다. 채널별로 새로 저장한 건수는 `result="created"`로 거릅니다.
- `revenue.ingest.retries`는 평소에 0이어야 합니다. 적재는 테이블 순서와 유일 키 순서를 고정해 쓰므로([ERD.md](ERD.md) 5절), 이 값이 늘면 잠금 순서를 다시 봅니다.
- `first.sale.notifications.enqueued`는 `FirstSaleNotificationEnqueuer`가 적재 트랜잭션이 커밋된 뒤(`@TransactionalEventListener(AFTER_COMMIT)`) 셉니다. 롤백되거나 재시도로 버려진 시도에서 넣은 행은 세지 않습니다.
- `first.sale.notifications.skipped`도 같은 클래스가 커밋된 뒤 셉니다. 알림이 없을 때 정책상 제외인지 누락인지 가리려고 둡니다. 예를 들어 `not_today`가 자정 직후에 늘면 지난 영업일 매출이 늦게 들어온 것입니다. 후보가 된 뒤 SQL에서 빠지는 경우(이미 알린 사업장, 같은 키의 취소가 있는 승인, 같은 사업장의 첫 건이 아닌 승인)는 세지 않습니다.
- 알림 대기 행 카운터는 처음에 `first.sale.notifications.created`였습니다. OpenMetrics가 카운터의 `_created` 접미사를 생성 시각 용도로 예약해 두어 이름이 바뀌어 나왔으므로, `enqueued`로 고쳤습니다(D-06).
- `deposit.dates.calculated`에는 처음에 `result` 태그(`done`, `waiting_calendar`)도 있었습니다. 2026-12-04에 공휴일이 적재되지 않은 연도를 기다리는 처리를 빼면서 이 태그도 없앴습니다([ERD.md](ERD.md) E-11).
- 두 지연 타이머는 백분위 히스토그램(`publishPercentileHistogram()`)으로 등록하므로 `_bucket` 시계열도 함께 나옵니다. Prometheus에서는 다음 식으로 p95를 봅니다.

```promql
histogram_quantile(0.95, sum by (le) (rate(first_sale_notification_latency_seconds_bucket[5m])))
```

이 값은 버킷 경계 사이를 보간한 근사값입니다. 정확한 p95는 다음 절처럼 DB에 남은 시각으로 계산합니다.

Spring Boot Actuator가 기본으로 등록하는 JVM 지표 등도 같은 엔드포인트에 나옵니다(`ApplicationSmokeTest`는 `jvm_memory_used_bytes`가 있는지 확인합니다). 이 문서는 그 목록을 다루지 않습니다.

## 알림 지연을 재는 방법

과제의 "적재 완료"는 원본 매출 행을 커밋한 시점입니다([SPEC_DECISIONS.md](SPEC_DECISIONS.md) S-01). 트랜잭션 안에서는 커밋 시각을 알 수 없으므로, 그 근사값인 `revenue.created_at`을 시작점으로 씁니다.

| 시각 | 기록하는 때 | 시계 |
|---|---|---|
| `revenue.received_at` | 적재 API가 요청 본문을 받은 직후, 레코드를 검증하기 전 | 애플리케이션 `Clock` |
| `revenue.created_at` | 매출 행을 INSERT할 때(컬럼 기본값) | DB `clock_timestamp()` |
| `first_sale_notification.printed_at` | 콘솔에 출력하기 직전, 대기 행을 잠근 같은 트랜잭션 안 | DB `clock_timestamp()` |

- 공식 지표 `first.sale.notification.latency`는 `printed_at - created_at`입니다. 시작과 끝을 같은 DB 시계로 재므로 인스턴스 사이의 시계 차이가 들어가지 않습니다. `printed_at`은 출력 기록이 실패했을 때 다시 출력하지 않도록 출력보다 먼저 기록하므로(D-02), 끝점은 출력 직전입니다. 그 차이는 출력 호출 한 번의 시간입니다. `created_at`은 커밋보다 몇 ms 이르므로, 지연을 조금 길게 잡는 쪽입니다([DESIGN_DECISIONS.md](DESIGN_DECISIONS.md) D-06).
- 보조 지표 `first.sale.notification.latency.from.received`는 `printed_at - received_at`입니다. 시작점이 애플리케이션 시계이므로, 애플리케이션과 DB 사이의 시계 차이가 그대로 더해집니다.
- 타이머 값은 알림을 출력한 인스턴스의 메모리에 쌓이고, 재시작하면 초기화됩니다. 부하 테스트는 DB에 남은 시각으로 `percentile_cont`를 계산했습니다. 쿼리는 [LOAD_TEST.md](LOAD_TEST.md) 13절에, 결과는 같은 문서 7절에 있습니다.

## 로그

애플리케이션 코드가 남기는 로그는 아래 6가지입니다. 모두 SLF4J로 남기고, 값은 `key=value` 형태로 이어 붙입니다. 주기 작업은 처리한 일이 있을 때만 `info`를 남깁니다.

| 수준 | 문구 | 남기는 곳 | 뜻 |
|---|---|---|---|
| WARN | `Ingest transaction hit a lock conflict: attempt={}, maxAttempts={}` | `RevenueIngestService` | 적재 트랜잭션이 잠금 충돌로 실패했습니다. 시도가 남았으면 다시 실행하고, 마지막 시도였으면 503으로 응답합니다. |
| WARN | `Ignored conflicting record: source={}, sourceTxnId={}, status={}` | `RevenueIngestWriter` | 이미 저장된 행과 키가 같고 내용이 다른 레코드를 저장하지 않았습니다(CONFLICT). 같은 요청 안에서 생긴 CONFLICT는 이 로그 없이 응답과 지표에만 남습니다. |
| INFO | `Printed pending first-sale notifications by polling: count={}` | `FirstSaleNotificationDispatcher` | 커밋 직후 출력이 놓친 행을 주기 조회가 출력했습니다. 평소에는 남지 않습니다. |
| WARN | `Failed to print first-sale notification: id={}` | `FirstSaleNotificationDispatcher` | 알림 하나를 출력하지 못했습니다. 출력 기록이 없으므로 다음 주기 조회가 다시 시도합니다. 스택 트레이스가 함께 남습니다. |
| INFO | `Enriched deposit dates: rows={}` | `DepositDateScheduler` | 한 주기에 입금예정일 보강이 처리한 행 수입니다. |
| WARN | `Deposit date enrichment failed` | `DepositDateScheduler` | 입금예정일 보강이 실패했습니다. 처리하지 못한 행은 PENDING으로 남아 다음 주기에 다시 시도합니다. 스택 트레이스가 함께 남습니다. |

### 민감 필드

`card_number`, `authorization_number`, `merchant_number`의 값은 위 로그 어디에도 나오지 않습니다([DESIGN_DECISIONS.md](DESIGN_DECISIONS.md) D-10).

- 로그가 담는 값은 `source`, `source_txn_id`, 표준 `status`, 알림 대기 행 id, 시도 횟수, 행 수뿐입니다.
- `card_number`는 검증 단계에서 지우므로 저장하지도 않습니다.
- 검증을 통과한 레코드 타입 `RevenueRecord`의 `toString`은 순번, `source`, `source_txn_id`, `status`만 보여 줍니다. 레코드가 로그나 예외 메시지에 찍혀도 원문은 나오지 않습니다.
- 콘솔 알림은 상호명, 거래 시각, 채널 이름, 금액만 출력합니다([SPEC_DECISIONS.md](SPEC_DECISIONS.md) S-15).

## 계측하지 않는 값

아래 값은 지표로 내보내지 않습니다. 알려진 빈틈이며, 지금은 DB를 직접 조회해 확인합니다.

- **아직 출력하지 않은 알림 대기 행 수.** 이 값을 보여 주는 게이지가 없습니다. `first_sale_notifications_enqueued_total`과 `first_sale_notifications_printed_total`의 차이로 짐작할 수는 있습니다. 하지만 카운터는 인스턴스마다 따로 세고 재시작하면 초기화되므로 정확하지 않습니다. 정확한 값은 `first_sale_notification`에서 `printed_at IS NULL`인 행 수입니다.
- **입금예정일을 기다리는 행 수.** `revenue`에서 `deposit_status`가 `PENDING`인 행 수는 지표가 없습니다. `deposit.dates.calculated`는 처리한 행만 세므로 밀린 양을 보여 주지 않습니다.
- **공휴일이 적재되지 않은 연도.** 입금예정일 계산이 공휴일 행이 없는 연도에 닿아도 로그나 지표가 남지 않고, 그 연도는 주말만 빼고 계산됩니다([ERD.md](ERD.md) 3.5절, E-11). 다음 연도 공휴일이 들어 있는지는 `holiday`를 연도별로 세어 확인합니다.
- **입금예정일 반영 지연.** 요청 수신부터 입금예정일을 채우기까지의 시간은 지표가 없습니다. 두 시각(`received_at`, `deposit_calculated_at`)은 행에 남습니다.
- **`source`별 건수.** 지표 태그에는 revenue_type만 있고 `source`는 없습니다.
- **요청 전체가 거부된 레코드 수.** 400이나 503으로 거부된 요청의 레코드는 `revenue.ingest.records`에 들어가지 않습니다.

## 로컬에서 확인하기

1. `./gradlew bootRun`으로 애플리케이션을 띄웁니다. Spring Boot의 Docker Compose 지원이 `compose.yaml`의 PostgreSQL과 Prometheus 컨테이너를 함께 띄웁니다.
2. http://localhost:8080/actuator/prometheus 를 열어 지표를 Prometheus 텍스트 형식으로 봅니다. 노출하는 actuator 엔드포인트는 `health`와 `prometheus`뿐입니다(`application.yaml`의 `management.endpoints.web.exposure.include`).
3. http://localhost:9090 에서 Prometheus를 엽니다. Prometheus는 `prometheus/prometheus.yml` 설정에 따라 `host.docker.internal:8080`의 `/actuator/prometheus`를 5초마다 수집합니다(job 이름 `unified-revenue`).

- 카운터는 처음 기록될 때 등록되므로, 센 일이 한 번 일어나기 전에는 보이지 않습니다. 예를 들어 재시도가 한 번도 없으면 `revenue_ingest_retries_total`도 없습니다. 두 지연 타이머는 애플리케이션이 시작할 때 등록되므로 처음부터 0으로 보입니다.
- 수집 대상은 이 컴퓨터에서 `bootRun`으로 띄운 인스턴스 하나입니다. 인스턴스를 여러 개 띄우면 `prometheus.yml`에 대상을 더하고, 카운터는 `sum`으로 합칩니다.
