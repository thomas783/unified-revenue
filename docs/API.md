# 적재 API

> 상태: 결정 (2026-12-04). 매출 레코드를 받는 `POST /api/v1/revenues`의 요청 형식, 검증 규칙, 레코드별 결과, 오류 응답, 재시도와 멱등성을 정리합니다.

이 문서는 구현된 동작을 적습니다. 왜 이렇게 정했는지는 [DESIGN_DECISIONS.md](DESIGN_DECISIONS.md) D-05(API 형태, 부분 실패, 검증)와 [ERD.md](ERD.md) 5절(적재 순서 규칙)에 있습니다.

## 요약

- 엔드포인트는 `POST /api/v1/revenues` 하나입니다. 과제 정의서 §2의 표준 포맷 매출 레코드(승인과 취소)를 최상위 JSON 배열로 받고, 한 배열에 채널이 섞여도 됩니다.
- 한 요청에는 레코드를 1,000건까지 보낼 수 있습니다.
- 응답은 200이고, 레코드마다 CREATED, DUPLICATE, CONFLICT, INVALID 가운데 하나를 돌려줍니다. 잘못된 레코드는 그 건만 INVALID가 되고, 나머지 레코드는 저장합니다.
- 모든 저장이 `INSERT … ON CONFLICT DO NOTHING`이므로 같은 요청을 다시 보내도 안전합니다.

## 요청

```bash
curl -X POST http://localhost:8080/api/v1/revenues \
  -H 'Content-Type: application/json' \
  -d '[{"business_id": 1001, "revenue_type": "CARD", "source": "SHINHAN", "source_txn_id": "50001",
        "status": "APPROVED", "amount": 15000, "transacted_at": "2026-11-27T09:14:05+09:00",
        "business_date": "2026-11-27", "card_number": "…"}]'
```

본문은 §2의 샘플과 같은 모양의 최상위 JSON 배열입니다. 래퍼 객체나 배치 ID는 없습니다. 필드 이름은 §2와 같은 snake_case입니다.

### 공통 필드

레코드는 두 단계로 검사합니다. 먼저 형식을 봅니다. 레코드가 JSON 객체인지 보고, `CommonFieldsParser`가 공통 필드 8개를 아래 표의 순서대로 검사한 뒤 채널 필드를 검사합니다. 그다음 DB가 그대로 받지 못하는 값을 거릅니다(아래 "저장 제약"). 처음 어긋난 규칙 하나가 그 레코드의 `reason`이 됩니다.

| 필드 | 규칙 |
|---|---|
| `business_id` | JSON 정수(64비트 범위). 문자열로 온 숫자는 받지 않습니다. |
| `revenue_type` | `CARD`, `DELIVERY_APP`, `ONLINE_SHOPPING` 가운데 하나 |
| `source` | 비어 있지 않은 문자열 |
| `source_txn_id` | 비어 있지 않은 문자열 |
| `status` | `APPROVED`, `CANCELED` 가운데 하나([ERD.md](ERD.md) E-10) |
| `amount` | JSON 정수(64비트 범위). 0과 음수도 받습니다. |
| `transacted_at` | 오프셋이 있는 ISO-8601 시각(예: `2026-11-27T09:14:05+09:00`) |
| `business_date` | `yyyy-MM-dd` 형식의 날짜 |

- 날짜와 시각은 연도가 0001~9999인 값만 받습니다. ISO-8601의 확장 연도(`+10000` 같은 값)가 PostgreSQL 범위를 넘으면 요청 전체가 실패하므로, 파서가 미리 거릅니다.
- `revenue_type`과 `source`의 조합(예: `CARD`에 `BAEMIN`)은 검사하지 않습니다.

### 채널 필드

채널 필드는 revenue_type별 전략(`ChannelFieldsParser` 구현)이 검증합니다. 전략은 시스템이 해석하는 필드만 보고, 나머지 채널 필드는 검증 없이 원문 컬럼(`raw_payload`)에 그대로 남깁니다.

- `CARD`와 `DELIVERY_APP`에는 해석하는 채널 필드가 없습니다.
- `ONLINE_SHOPPING`은 `product_type` 하나를 해석합니다. 이 필드는 문자열이거나 null이거나 없어야 하고, 그 밖의 값이면 INVALID입니다.
- `source`가 `NAVER_SMARTSTORE`이고 `product_type`이 `DELIVERY`인 레코드는 네이버 배송비 라인입니다. 저장은 하지만 첫 매출 알림 대상에서는 뺍니다([SPEC_DECISIONS.md](SPEC_DECISIONS.md) S-11).

### 저장 제약

형식과 채널 필드를 통과한 레코드에서, DB가 거부하거나 바꿔 저장하는 값을 아래 순서대로 거릅니다. 규칙은 `StorageConstraints`에 모여 있습니다.

1. `source`는 30자, `source_txn_id`는 100자 이하여야 합니다. 길이는 PostgreSQL처럼 코드 포인트로 셉니다. 두 값은 `revenue` 테이블의 `source varchar(30)`, `source_txn_id varchar(100)`과 같습니다.
2. `card_number`를 뺀 원문에 저장할 수 없는 문자가 없어야 합니다. 자세한 기준은 아래와 같습니다.

`card_number`를 뺀 원문의 필드 이름과 문자열 값에 U+0000이나 짝 없는 서로게이트가 있으면, 그 레코드는 INVALID입니다. 중첩된 객체와 배열 안의 값도 검사합니다. U+0000은 PostgreSQL의 jsonb와 text가 받지 않아 요청 전체를 실패시킵니다. 짝 없는 서로게이트는 JDBC가 `?`로 바꿔 저장하므로 원문이 달라집니다([DESIGN_DECISIONS.md](DESIGN_DECISIONS.md) D-05의 DB 제약 사전 검사).

### 민감 필드

- `card_number`는 revenue_type과 상관없이 검증 단계에서 지웁니다. 어떤 컬럼에도, 원문 컬럼에도 저장하지 않습니다([DESIGN_DECISIONS.md](DESIGN_DECISIONS.md) D-10).
- `authorization_number`와 `merchant_number`는 원문 컬럼에 그대로 저장합니다.
- 세 필드의 값은 응답, 로그, 콘솔, 오류 메시지에 나오지 않습니다. INVALID의 `reason`도 필드 이름만 담고 값은 담지 않습니다.

## 응답

### 본문

```json
{
  "summary": {"created": 1, "duplicate": 0, "conflict": 0, "invalid": 0},
  "results": [{"index": 0, "source": "SHINHAN", "source_txn_id": "50001", "result": "CREATED", "reason": null}]
}
```

| 필드 | 뜻 |
|---|---|
| `summary` | 결과별 건수. 네 키(`created`, `duplicate`, `conflict`, `invalid`)는 0건이어도 모두 들어갑니다. |
| `results` | 레코드별 결과. 요청 배열의 모든 레코드가 요청 배열과 같은 순서로 들어갑니다. |
| `results[].index` | 요청 배열에서의 순번(0부터) |
| `results[].source`, `results[].source_txn_id` | 요청에 담긴 값. INVALID 레코드에서 값이 없거나, 문자열이 아니거나, 저장할 수 없는 문자가 들어 있으면 null입니다. |
| `results[].result` | `CREATED`, `DUPLICATE`, `CONFLICT`, `INVALID` 가운데 하나 |
| `results[].reason` | CREATED면 null이고, 그 밖의 결과에는 이유 문구가 들어갑니다. |

- 응답의 JSON 키는 요청과 같은 snake_case입니다. `application.yaml`의 `spring.jackson.property-naming-strategy: SNAKE_CASE`가 맞춥니다.
- 빈 배열을 보내면 200과 함께 모든 건수가 0인 응답을 돌려줍니다.
- 모든 레코드가 INVALID여도 응답은 200입니다.

### 레코드별 결과

중복을 판단하는 키는 (`source`, `source_txn_id`)입니다([SPEC_DECISIONS.md](SPEC_DECISIONS.md) S-09). 승인과 취소는 `revenue`에 `status`가 다른 행으로 저장합니다. 유일 키가 (`source`, `source_txn_id`, `status`)이므로 키는 종류(승인, 취소)마다 따로 봅니다. 같은 키의 승인과 취소는 서로 중복이 아니어서 둘 다 CREATED입니다([ERD.md](ERD.md) E-7).

| 결과 | 조건 | `reason` |
|---|---|---|
| CREATED | 같은 종류에 그 키가 없어서 새로 저장했습니다. | null |
| DUPLICATE | 같은 종류, 같은 키, 같은 내용의 레코드가 이미 저장되어 있거나 같은 요청의 앞쪽에 있습니다. 저장하지 않습니다. | `이미 저장된 레코드입니다.` 또는 `같은 요청에 같은 레코드가 이미 있습니다.` |
| CONFLICT | 같은 종류, 같은 키인데 내용이 다른 레코드가 이미 저장되어 있거나 같은 요청의 앞쪽에 있습니다. 저장하지 않습니다. | `같은 키로 내용이 다른 레코드가 이미 저장되어 있습니다.` 또는 `같은 요청에 같은 키로 내용이 다른 레코드가 이미 있습니다.` |
| INVALID | 검증 규칙 하나에 어긋났습니다. 그 레코드만 저장하지 않습니다. | 어긋난 규칙. 예: `status는 APPROVED, CANCELED 가운데 하나여야 합니다.` |

- 내용 비교는 `card_number`를 뺀 원문끼리 합니다. 이미 저장된 행과는 jsonb로 비교하므로 키 순서와 공백은 결과에 영향을 주지 않습니다. 같은 요청 안의 레코드끼리도 같은 기준으로 비교합니다. 숫자는 값으로 비교하므로 `1`, `1.0`, `1.00`처럼 표기만 다른 값은 같은 내용입니다. 소수는 자릿수를 잃지 않고 받은 그대로 저장합니다. `card_number`만 다른 재전송은 DUPLICATE입니다.
- 같은 요청 안에서 같은 종류, 같은 키가 겹치면 배열 순서상 첫 레코드만 저장 후보가 됩니다.
- CONFLICT 레코드의 원문은 어디에도 남지 않습니다([ERD.md](ERD.md) E-8, [SPEC_DECISIONS.md](SPEC_DECISIONS.md) S-10). 이미 저장된 행과 부딪힌 CONFLICT는 경고 로그로도 남습니다([MONITORING.md](MONITORING.md)).
- 이미 저장된 행은 갱신하지 않으므로 UPDATED 결과는 없습니다.

### 부분 실패

INVALID 레코드는 저장하기 전에 빠지고, 나머지 레코드는 트랜잭션 하나로 저장합니다. DB가 거부하거나 바꿔 저장할 값은 검증 단계가 미리 INVALID로 거르므로, 레코드 하나의 값 때문에 요청 전체가 실패하지 않습니다. 요청 전체가 실패하는 경우는 아래 "오류 응답" 표의 경우뿐입니다. 저장이 트랜잭션 하나이므로, 실패한 요청이 쓴 행은 함께 롤백됩니다.

## 오류 응답

| 상태 | 조건 | 본문 |
|---|---|---|
| 400 | 본문이 JSON 배열이 아닙니다. | `ProblemDetail`. `detail`은 `요청 본문은 매출 레코드의 JSON 배열이어야 합니다.` |
| 400 | 배열이 1,000건을 넘습니다. | `ProblemDetail`. `detail`은 `한 요청에는 매출 레코드를 최대 1000건까지 보낼 수 있습니다.` |
| 400 | JSON 문법이 틀렸습니다. | Spring의 기본 오류 응답 |
| 503 | 잠금 충돌로 저장을 3번 시도해 모두 실패했습니다. | `ProblemDetail`. `detail`은 `동시에 들어온 요청과 충돌해 처리하지 못했습니다. 같은 요청을 다시 보내 주세요.` |
| 500 | 검증이 거르지 못한 DB 데이터 오류나 DB 장애가 났습니다. | Spring의 기본 오류 응답 |

`ProblemDetail` 본문은 `RevenueIngestExceptionHandler`가 만듭니다.

## 재시도와 멱등성

### 서버의 재시도

`RevenueIngestService`는 저장(`RevenueIngestWriter.store`)이 데드락 같은 잠금 충돌(`PessimisticLockingFailureException`)로 실패하면 저장을 새 트랜잭션으로 다시 실행합니다. 첫 시도를 포함해 최대 3번 실행하고, 3번 모두 실패하면 503을 돌려줍니다.

- 잠금 충돌로 저장이 실패할 때마다(마지막 실패 포함) `revenue.ingest.retries` 지표가 늘고 경고 로그가 남습니다. 적재는 테이블 순서와 유일 키 순서를 고정해 쓰므로([ERD.md](ERD.md) 5절), 이 값은 평소에 0이어야 합니다.
- 롤백된 시도가 만든 알림 대기 행은 출력되지 않습니다. 알림 출력은 트랜잭션이 커밋된 뒤에만 시작합니다.

### 클라이언트의 재전송

503을 받았거나 응답 전에 연결이 끊겼으면, 같은 본문을 다시 보냅니다. 모든 쓰기가 `INSERT … ON CONFLICT DO NOTHING`이므로 결과가 같습니다.

- 앞선 요청이 이미 저장한 레코드는 DUPLICATE로 응답합니다. 저장된 행은 늘지 않습니다.
- 알림 대기 행에는 사업장·영업일 유일 제약이 있으므로, 재전송으로 첫 매출 알림이 다시 나가지 않습니다([DESIGN_DECISIONS.md](DESIGN_DECISIONS.md) D-02).

### 동시 요청

한 인스턴스에서 동시에 실행하는 적재 트랜잭션은 8개까지입니다(`revenue.ingest.max-concurrent-writes`). 한도를 넘은 요청은 거부되지 않고 차례를 기다립니다. 기다리는 동안에는 DB 연결을 쥐지 않으므로, 연결 풀 10개 가운데 남은 연결을 알림 출력과 입금예정일 보강이 씁니다([LOAD_TEST.md](LOAD_TEST.md) 7.5절).

## 적재 뒤에 일어나는 일

응답은 트랜잭션이 커밋된 직후에 나갑니다. 첫 매출 알림 출력과 입금예정일 계산은 응답을 기다리게 하지 않습니다.

### 첫 매출 알림

이번 요청에서 새로 저장한(CREATED) 승인 가운데 아래 조건을 모두 만족하는 승인으로, 사업장·영업일마다 알림 대기 행(`first_sale_notification`)을 하나 만듭니다.

- `business_date`가 오늘(KST)입니다([SPEC_DECISIONS.md](SPEC_DECISIONS.md) S-02).
- `amount`가 0보다 큽니다.
- 네이버 배송비 라인이 아닙니다(S-11).
- 같은 키의 취소가 이미 저장되어 있지 않고, 같은 요청에도 없습니다(S-12).

조건을 만족하는 승인이 여럿이면 배열 순서상 첫 승인으로 만듭니다(S-03). 같은 사업장·영업일의 대기 행이 이미 있으면 만들지 않습니다. 이미 알린 거래가 나중에 취소되어도 알림을 다시 내지 않습니다(S-12).

대기 행은 커밋 직후 리스너가 별도 스레드에서 콘솔에 출력합니다. 리스너가 놓친 행은 5초 주기 조회가 출력합니다([DESIGN_DECISIONS.md](DESIGN_DECISIONS.md) D-02). 문구는 제목 줄과 본문 줄의 두 줄입니다(S-15).

### 입금예정일

저장할 때는 입금예정일을 채우지 않습니다. 별도 스케줄러가 1초 간격으로 돌며, `business_date` 다음 날부터 주말과 공휴일을 빼고 두 번째 영업일을 채웁니다. 취소 행에는 같은 규칙으로 차감 예정일을 채웁니다. 공휴일 테이블에 없는 평일은 영업일로 셉니다. 그래서 다음 연도 공휴일이 아직 적재되지 않았으면 그 연도의 날짜는 주말만 빼고 계산합니다([DESIGN_DECISIONS.md](DESIGN_DECISIONS.md) D-01, [SPEC_DECISIONS.md](SPEC_DECISIONS.md) S-06~S-08, [ERD.md](ERD.md) E-11).
