# ERD와 테이블 설계

> 상태: 결정 (2026-12-03, 2026-12-04, 2026-12-05 갱신). 결정 문서([SPEC_DECISIONS](./SPEC_DECISIONS.md), [DESIGN_DECISIONS](./DESIGN_DECISIONS.md))에서 정한 내용을 테이블 구조로 옮긴 문서입니다. 7절의 E-1~E-10은 사용자가 정했고, E-11과 5절의 적재 순서 규칙은 PR #7 리뷰의 지적을 반영해 정했습니다. E-11은 2026-12-04에 사용자가 다시 바꿨습니다. 제출하는 스키마의 원본은 Flyway 마이그레이션 SQL `src/main/resources/db/migration/V1__create_schema.sql` 한 파일이며, 이 문서는 그 설계 근거입니다.

마이그레이션은 처음에 네 파일이었습니다. V1은 스키마, V2는 2026·2027년 공휴일, V3는 사업장 기본키 이름 변경, V4는 승인과 취소를 한 테이블로 합친 변경이었고, 최종 상태를 한 파일로 모은 `db/schema.sql`도 따로 두었습니다. 2026-12-04에 사용자가 네 파일을 V1 하나로 합치고 `db/schema.sql`을 지우기로 했습니다. 제출 전까지 배포한 적이 없어 기준선을 다시 잡아도 안전하고, 한 파일이 읽기 쉽기 때문입니다. 지금 V1에는 최종 스키마와 2026·2027년 공휴일이 함께 있습니다. 앞으로 스키마를 바꿀 때는 새 버전 파일을 추가합니다. 합치기 전의 파일로 만든 로컬 DB는 Flyway 검증에 실패하므로 `docker compose down -v`로 지우고 다시 만들어야 합니다. 이때 로컬 데이터도 함께 지워집니다. 이 문서에 나오는 V2, V3, V4는 합치기 전의 파일을 가리키는 기록입니다.

## 1. 설계 근거

| 결정 | 테이블 설계에 주는 영향 |
|---|---|
| S-17: "단일 테이블"은 채널과 상관없이 표준화된 한 가지 형태의 테이블에 담는다는 뜻 | 채널별 테이블을 두지 않습니다. 승인과 취소를 모두 `revenue` 한 테이블에 담고, 모든 채널을 같은 형태로 받습니다. 같은 거래의 승인과 취소는 `status`가 다른 두 행입니다(E-7). |
| D-04: 공통 필드는 타입이 있는 컬럼, 채널별 필드와 원문은 JSON | 공통 필드만 컬럼으로 두고, 나머지는 `raw_payload`(JSON)에 둡니다(E-1). |
| S-09, D-03: 중복 판단 키 (source, source_txn_id), SEQUENCE 대리키, 배치 적재 | `revenue`에 유일 제약 (source, source_txn_id, status)를 두어 같은 키를 종류(승인, 취소)마다 따로 보고, `INSERT … ON CONFLICT DO NOTHING`으로 여러 행을 한 번에 넣습니다. |
| S-10, S-12: 같은 키의 취소가 있으면 취소된 거래이고, 늦게 온 승인이 이를 되돌리지 않음. 취소가 먼저 온 거래로는 알림을 보내지 않음 | 취소는 언제나 `revenue`에 CANCELED 행으로 쌓고, 승인 행을 갱신하지 않습니다. 승인을 저장할 때 같은 키의 CANCELED 행이 있으면 알림 대기 행을 만들지 않습니다. |
| D-02: 트랜잭셔널 아웃박스, 사업장·영업일마다 한 행 | `first_sale_notification`에 유일 제약 (business_id, business_date)를 두고, 매출과 같은 트랜잭션에서 넣습니다. |
| D-01, S-08: 원본을 먼저 커밋하고 입금예정일은 별도 스케줄러가 채움. 취소 행도 같은 규칙 | `revenue`에 입금예정일 보강 상태 컬럼과, 보강을 기다리는 행만 담는 부분 인덱스를 둡니다. 승인 행과 취소 행을 같은 규칙으로 보강합니다. |
| D-07: 인스턴스 여러 개, 하루 수백만 건 | 적재는 INSERT만으로 끝나 기존 행을 잠그지 않습니다. 디스패처와 보강 작업은 `FOR UPDATE SKIP LOCKED`로 행을 나눠 가져가고, 폴링 대상만 담는 부분 인덱스로 테이블이 커져도 조회 비용이 일정하게 합니다. |
| S-13: 사업장 테이블은 이미 있다고 가정, 없으면 대체 문구 | `business`를 두되 `revenue.business_id`에는 외래 키를 걸지 않습니다. 사업장 테이블에 없는 사업장의 레코드도 저장해야 하기 때문입니다. |
| S-07: 관공서 공휴일 | `holiday`에 날짜와 이름을 둡니다. |
| D-09: KST, `timestamptz` | 모든 시각 컬럼은 `timestamptz`, 날짜 컬럼은 `date`입니다. |
| D-10: `card_number`는 저장하지 않음 | 원문 JSON에서도 `card_number`를 뺀 뒤 저장합니다. |

## 2. ERD

```mermaid
erDiagram
    business |o..o{ revenue : "revenue.business_id → business.id (논리 참조, FK 없음)"
    revenue |o..o| revenue : "같은 거래의 승인 행과 취소 행, (source, source_txn_id) 자연키, FK 없음"
    revenue ||--o| first_sale_notification : "revenue_id (알림을 일으킨 승인)"

    revenue {
        bigint id PK "SEQUENCE"
        bigint business_id
        varchar revenue_type "CARD, DELIVERY_APP, ONLINE_SHOPPING"
        varchar source UK "UK(source, source_txn_id, status)"
        varchar source_txn_id UK
        varchar status UK "APPROVED, CANCELED(E-9)"
        bigint amount
        timestamptz transacted_at
        date business_date
        jsonb raw_payload "card_number 제외 원문(E-1)"
        timestamptz received_at "요청 수신"
        timestamptz created_at "저장 시각"
        varchar deposit_status "PENDING, DONE, FAILED"
        date deposit_date "보강 전 NULL, 취소 행은 차감 예정일"
        timestamptz deposit_calculated_at
    }

    first_sale_notification {
        bigint id PK "E-3"
        bigint business_id UK "UK(business_id, business_date)"
        date business_date UK
        bigint revenue_id FK
        jsonb payload "문구 재료(E-2)"
        timestamptz created_at
        timestamptz printed_at "출력 전 NULL"
    }

    business {
        bigint id PK
        varchar name "상호명"
    }

    holiday {
        date holiday_date PK
        varchar name
    }
```

## 3. 테이블 정의

표준 포맷의 `status`가 APPROVED인 레코드와 CANCELED인 레코드를 모두 `revenue`에 넣습니다. 같은 거래의 승인과 취소는 `status`가 다른 두 행입니다. 그 밖의 `status`는 받지 않습니다(E-10).

### 3.1 `revenue` (매출: 승인과 취소)

| 컬럼 | 타입 | NULL | 설명 |
|---|---|---|---|
| `id` | `bigint` | N | 대리키. 시퀀스로 만듭니다(D-03). |
| `business_id` | `bigint` | N | 사업장 ID. `business`에 외래 키를 걸지 않습니다(S-13). |
| `revenue_type` | `varchar(20)` | N | CARD, DELIVERY_APP, ONLINE_SHOPPING. 관측성의 "채널" 단위입니다(S-16). |
| `source` | `varchar(30)` | N | SHINHAN, KB, HYUNDAI, BC, BAEMIN, COUPANG_EATS, YOGIYO, NAVER_SMARTSTORE. 모르는 값도 받습니다(S-14의 대체 표시). |
| `source_txn_id` | `varchar(100)` | N | 원천 거래 ID. 숫자처럼 보여도 문자열입니다(D-04). |
| `status` | `varchar(20)` | N | APPROVED 또는 CANCELED(CHECK). 유일 키 (source, source_txn_id, status)의 일부입니다(E-9). |
| `amount` | `bigint` | N | 원 단위 정수. 받은 그대로 저장합니다(S-18). |
| `transacted_at` | `timestamptz` | N | 거래 시각. 알림의 {HH:mm}에 씁니다(S-15). |
| `business_date` | `date` | N | 상류가 준 영업일. 알림 단위이자 입금예정일 기준일입니다(S-05, S-06). |
| `raw_payload` | `jsonb` | N | 받은 레코드 원문에서 `card_number`를 뺀 것(D-10). 채널별 필드는 여기서 읽습니다(E-1). |
| `received_at` | `timestamptz` | N | 애플리케이션이 요청을 받은 시각(D-06) |
| `created_at` | `timestamptz` | N | 행을 저장한 시각. "적재 완료"(원본 커밋)의 근사값으로 지연 측정에 씁니다(S-01). |
| `deposit_status` | `varchar(20)` | N | PENDING(기본값), DONE, FAILED(D-01) |
| `deposit_date` | `date` | Y | 입금예정일. 취소 행에서는 차감(상계) 예정일로 해석합니다(S-08). 보강 전에는 NULL입니다. |
| `deposit_calculated_at` | `timestamptz` | Y | 입금예정일을 채운 시각. 주입한 `Clock`으로 기록합니다(D-09). |

취소 행의 공통 필드는 취소 레코드에 들어 있는 그대로입니다(예: `transacted_at`은 취소 레코드가 준 시각). 행은 저장한 뒤 입금예정일 보강 컬럼만 바뀝니다.

### 3.2 승인과 취소의 연결

취소 행은 원거래(승인 행)와 외래 키 없이 (source, source_txn_id)로 연결합니다. 취소가 승인보다 먼저 오거나, 원거래가 끝내 오지 않을 수 있기 때문입니다. 샘플의 취소 3건(50002, B2KX9900187, CE20261127002)은 모두 짝이 되는 승인이 없습니다.

한 거래의 상태는 `revenue`에서 같은 (source, source_txn_id)의 행을 모아 보면 셋 가운데 하나입니다.

| APPROVED 행 | CANCELED 행 | 거래 상태 |
|---|---|---|
| 있음 | 없음 | 승인 |
| 있음 | 있음 | 승인 후 취소(또는 취소가 먼저 온 뒤 승인) |
| 없음 | 있음 | 원거래를 알 수 없는 취소 |

처음에는 취소를 별도 테이블 `revenue_claim`에 담았습니다. 이 테이블은 `revenue`와 컬럼이 같았고, 값이 CANCEL 하나뿐인 `claim_type`만 더 있었습니다. 2026-12-04에 한 테이블로 합치면서(E-7), V4 마이그레이션이 `revenue_claim`의 행을 `revenue`의 CANCELED 행으로 옮기고 테이블을 지웠습니다. 옮긴 행의 id는 `revenue_id_seq`에서 새로 받습니다. 두 테이블의 시퀀스가 따로라 id가 겹칠 수 있기 때문입니다. `revenue_claim`의 시퀀스와 인덱스도 테이블과 함께 없어졌습니다. V4는 마지막에 `ANALYZE revenue`로 통계를 갱신했습니다. 빈 통계로 만든 실행 계획이 큰 테이블을 훑는 채로 남지 않게 하려는 것이었습니다([LOAD_TEST](./LOAD_TEST.md) 5.1절). 같은 날 V4를 V1로 합치면서 행을 옮기는 단계와 `ANALYZE`는 없어졌습니다. 지금 V1은 `status`가 있는 `revenue`를 빈 테이블로 만들므로 옮길 행이 없습니다.

### 3.3 `first_sale_notification` (알림 대기 행, 아웃박스)

| 컬럼 | 타입 | NULL | 설명 |
|---|---|---|---|
| `id` | `bigint` | N | 대리키(E-3) |
| `business_id` | `bigint` | N | 사업장 ID |
| `business_date` | `date` | N | 영업일. (business_id, business_date)에 유일 제약을 둡니다(D-02). |
| `revenue_id` | `bigint` | N | 알림을 일으킨 승인. `revenue.id` 외래 키 |
| `payload` | `jsonb` | N | 출력할 문구의 재료(상호명, 거래 시각 HH:mm, 채널 표시 이름, 금액)를 대기 행을 만들 때 채웁니다. 사업장 테이블에 없으면 이때 대체 문구를 넣습니다. 메시지 큐를 도입하면 그대로 메시지 본문이 됩니다(E-2). |
| `created_at` | `timestamptz` | N | 대기 행을 만든 시각. 매출과 같은 트랜잭션에서 만들어집니다. |
| `printed_at` | `timestamptz` | Y | 콘솔 출력 시각. 출력 직전에 같은 트랜잭션에서 기록합니다. NULL이면 출력 대기입니다. |

대기 행은 이번 요청에서 새로 저장된 승인 가운데 아래 조건을 모두 만족하는 것으로만 만듭니다.

- `amount`가 0보다 큽니다(S-11).
- `business_date`가 오늘(KST)입니다(S-02).
- 네이버 배송비 라인(`product_type` DELIVERY)이 아닙니다(S-11).
- 같은 (source, source_txn_id)의 CANCELED 행이 아직 없습니다(S-12).

### 3.4 `business` (사업장)

| 컬럼 | 타입 | NULL | 설명 |
|---|---|---|---|
| `id` | `bigint` | N | 사업장 ID. 다른 테이블의 `business_id`가 이 값을 가리킵니다. |
| `name` | `varchar(100)` | N | 상호명. 이 테이블에 없는 사업장은 "사업장 {business_id}"로 출력합니다(S-13). |

기본키 이름은 처음에 `business_id`였으나, 다른 테이블처럼 기본키는 `id`, 다른 테이블을 가리키는 컬럼은 `<테이블>_id`로 맞추려고 V3 마이그레이션에서 `id`로 바꿨습니다(사용자, 2026-12-03). 이미 적용된 V1을 고치면 기존 DB의 Flyway 체크섬이 어긋나므로 새 마이그레이션으로 바꿨습니다. 2026-12-04에 마이그레이션을 합친 뒤로는 V1이 처음부터 `id`로 만듭니다.

운영에는 이미 있는 테이블이라고 가정합니다. 이 저장소에서는 같은 역할의 테이블을 운영 마이그레이션(`db/migration`)으로 만들고, 샘플의 상호명 세 건은 로컬·테스트에서만 적용하는 Flyway 위치(`db/seed`의 반복 마이그레이션 `R__sample_business.sql`)에 넣습니다. 이 위치는 `local` 프로파일(`bootRun`과 테스트)에서만 켭니다(E-6).

### 3.5 `holiday` (공휴일)

| 컬럼 | 타입 | NULL | 설명 |
|---|---|---|---|
| `holiday_date` | `date` | N | 관공서 공휴일(대체·임시공휴일, 선거일 포함) |
| `name` | `varchar(50)` | N | 공휴일 이름 |

공휴일은 기준 데이터이므로 운영 마이그레이션에 넣습니다. 2026년 목록은 [DOMAIN_NOTES](./DOMAIN_NOTES.md) T03에 출처와 함께 있습니다. 2026년 말 영업일의 입금예정일은 2027년으로 넘어가므로, 2027년 목록도 함께 넣었습니다(E-6). 두 해의 목록은 처음에 공휴일 마이그레이션 V2에 있었고, 지금은 V1에 있습니다. 2027년 목록은 우주항공청 「2027년 월력요항」(2026-06-29 발표)과 한국천문연구원 천문우주지식정보 달력자료로 확인했고, 공휴일 24일이 보도자료의 수와 맞습니다. 다음 연도 목록은 매년 연말 전에 새 마이그레이션으로 추가합니다.

2026-12-03에 Flyway에는 DDL만 두고 공휴일을 따로 넣는 방식(repeatable 마이그레이션 `db/reference/R__holidays.sql`, 또는 시작할 때 데이터 파일을 연도 단위로 동기화하는 ApplicationRunner)을 검토했습니다. 사용자가 지금 방식(연도마다 versioned 마이그레이션)을 유지하기로 했습니다.

영업일 계산은 주말과 이 테이블에 있는 날짜만 뺍니다. 그 밖의 날은 모두 영업일로 셉니다. 공휴일 행이 하나도 없는 연도도 따로 가리지 않습니다(E-11). 그래서 다음 연도 목록을 연말 전에 넣는 운영 규칙만이 이 계산을 지킵니다. 이 규칙을 놓치면 그 연도의 입금예정일은 주말만 빼고 계산되고, 이를 알리는 로그나 지표는 없습니다. 사용자는 2026-12-04에 이 한계를 받아들였습니다.

후속 작업(사용자, 2026-12-04): 지금은 공휴일 목록을 사람이 확인해 마이그레이션 SQL에 직접 넣습니다. 그래서 연도마다 파일을 추가해야 하고, 연중에 새로 지정되는 임시공휴일은 누군가 파일을 추가하기 전까지 반영되지 않습니다. 후속 작업으로 공휴일 API를 주기적으로 호출해 이번 연도와 다음 연도 목록을 `holiday`에 넣는 작업으로 바꿔야 합니다. 후보는 공공데이터포털의 한국천문연구원 특일 정보 API입니다. 이 작업을 만들 때는 다음을 정해야 합니다.

- 받은 목록은 보정하지 않고 그대로 저장합니다. 이미 있는 날짜를 어떻게 처리할지(건너뛸지, 이름을 갱신할지)를 정해야 합니다.
- 호출이 실패하면 기존 행으로 계산을 계속합니다. 다음 연도 목록이 정한 날까지 비어 있으면 경고를 남겨, 지금은 없는 신호를 만듭니다.
- 이미 입금예정일을 계산한 기간에 임시공휴일이 새로 지정되면, 그 행들을 다시 계산할지 정해야 합니다.

## 4. 제약과 인덱스

| 테이블 | 이름 | 정의 | 용도 |
|---|---|---|---|
| `revenue` | `uk_revenue_source_txn_status` | UNIQUE (`source`, `source_txn_id`, `status`) | 같은 승인, 같은 취소의 중복 적재 방지. `ON CONFLICT`의 기준. 승인 저장 때 같은 키의 CANCELED 행이 있는지 찾는 데에도 씁니다. |
| `revenue` | `ix_revenue_deposit_pending` | (`id`) WHERE `deposit_status` = 'PENDING' | 보강을 기다리는 행만 담는 부분 인덱스. 보강이 끝난 행이 쌓여도 크기가 늘지 않습니다. |
| `first_sale_notification` | `uk_first_sale_business_date` | UNIQUE (`business_id`, `business_date`) | 사업장·영업일마다 대기 행 하나. 동시 요청과 재전송에서 알림 중복을 막습니다. |
| `first_sale_notification` | `ix_first_sale_unprinted` | (`id`) WHERE `printed_at` IS NULL | 출력을 기다리는 행만 담는 부분 인덱스 |
| `first_sale_notification` | FK | `revenue_id` → `revenue.id` | |
| `revenue` | CHECK | `status`, `revenue_type`, `deposit_status` 값 목록, `deposit_status`와 `deposit_date`의 짝 | E-5. `source`에는 두지 않습니다. |

V4 전에는 `revenue`의 유일 키가 `uk_revenue_source_txn` UNIQUE (`source`, `source_txn_id`)였고, `revenue_claim`에는 유일 키 (`source`, `source_txn_id`, `claim_type`)와 `revenue`와 같은 구성의 부분 인덱스, CHECK 제약이 따로 있었습니다. 2026-12-04에 E-11을 바꾸기 전에는 공휴일을 기다리는 행을 위한 부분 인덱스 `ix_revenue_deposit_waiting_calendar`와 CHECK 제약 `ck_revenue_deposit_waiting_year`도 있었습니다.

## 5. 주요 쓰기·조회 경로

여러 인스턴스가 동시에 같은 경로를 실행해도 결과가 같도록, 한 번만 일어나야 하는 처리는 모두 DB 제약이나 행 잠금으로 보장합니다(D-07). 적재는 INSERT만 하므로 이미 저장된 행을 잠그지 않습니다.

1. 적재(요청 하나가 트랜잭션 하나)
   - 적재 트랜잭션은 동시에 최대 `revenue.ingest.max-concurrent-writes`개(기본 8)만 실행합니다. DB 연결 풀(10)의 나머지는 디스패처 같은 배경 작업 몫입니다(D-02).
   - 레코드를 검증합니다. `status`가 APPROVED나 CANCELED가 아니면 그 레코드만 INVALID로 응답하고 지표로 셉니다(E-10, D-05).
   - APPROVED와 CANCELED를 함께 `INSERT INTO revenue (…, status, …) VALUES (…), (…) ON CONFLICT (source, source_txn_id, status) DO NOTHING RETURNING id, source, source_txn_id, status` 한 문장으로 넣습니다.
   - 데드락을 막으려고 넣는 순서를 고정합니다. 테이블은 `revenue` → `first_sale_notification` 순서로 쓰고, 각 INSERT의 행은 유일 키 순서로 정렬합니다. `revenue`는 (source, source_txn_id, status) 순서(코드의 `RevenueRowKey`)이고, `first_sale_notification`은 (business_id, business_date) 순서입니다. `ON CONFLICT`는 같은 키를 넣은 다른 트랜잭션이 아직 진행 중이면 그 트랜잭션이 끝나기를 기다리므로, 요청마다 키를 잡는 순서가 다르면 서로 기다리다 데드락이 날 수 있기 때문입니다. 그래도 데드락(`40P01`)이나 직렬화 오류(`40001`)가 나면 요청 트랜잭션 전체를 횟수 제한을 두고 다시 실행합니다. 모든 쓰기가 `ON CONFLICT`라 다시 실행해도 결과가 같습니다.
   - 들어가지 않은 레코드(이미 있는 키)는 저장된 행을 (source, source_txn_id, status)로 한 번에 잠금 없이 읽어 원문을 비교합니다. 내용이 같으면 중복으로 응답합니다. 내용이 다르면 저장하지 않고 충돌로 응답하며, 로그(`card_number` 같은 민감 필드 제외)와 지표로 셉니다(E-8).
   - 새로 저장된 승인은 같은 트랜잭션 안에서 이벤트(`ApprovalsStoredEvent`)로 알림 쪽(`FirstSaleNotificationEnqueuer`)에 넘어갑니다. 알림 쪽은 그 가운데 3.3절 조건을 만족하는 것으로 `INSERT INTO first_sale_notification (…) SELECT … WHERE NOT EXISTS (같은 키의 CANCELED 행) ON CONFLICT (business_id, business_date) DO NOTHING`을 실행합니다. 같은 요청 안에 같은 사업장·영업일이 여러 건이면, 취소 행이 있는 승인을 먼저 거른 뒤 남은 승인 가운데 배열 순서상 첫 건을 SQL에서 고릅니다(S-03, S-12). `SELECT DISTINCT ON (business_id, business_date) … ORDER BY business_id, business_date, 배열 순번`으로 고르므로 (business_id, business_date) 순서로 넣는 잠금 순서도 유지됩니다. 후보를 먼저 하나로 줄인 뒤 취소를 거르면 취소된 승인이 자리를 차지해 같은 요청의 다른 승인으로 알리지 못하므로, 이 순서를 지킵니다(PR #9 리뷰). INSERT 전에는 이미 알림 대기 행이 있는 사업장을 조회해 후보에서 뺍니다. 그런 사업장은 어차피 유일 제약이 건너뛰므로 결과는 같고, 평소에는 상호명 조회와 INSERT 없이 끝납니다. 아직 커밋되지 않은 다른 트랜잭션의 행은 이 조회에 보이지 않지만, 그 사업장은 후보로 남아 유일 제약이 가릅니다.
   - 취소 확인은 `NOT EXISTS (SELECT 1 FROM revenue c WHERE c.source = v.source AND c.source_txn_id = v.source_txn_id AND c.status = 'CANCELED')`입니다. 키는 승인 행과 조인하지 않고 VALUES로 직접 받고, 유일 키 인덱스 `uk_revenue_source_txn_status`로 찾습니다. 통계가 빈 테이블에서 만든 일반 계획이 남아 있으면 이 확인이 `revenue`를 순차 스캔할 수 있습니다([LOAD_TEST](./LOAD_TEST.md) 5.1절).
   - 승인과 같은 키의 취소가 다른 인스턴스에서 동시에 커밋되면, 승인 쪽에서 취소 행이 보이지 않아 알림이 나갈 수 있습니다. 이 경우는 "알린 뒤 취소된 경우"와 같게 다루고 다시 알리지 않습니다(S-12).
2. 알림 디스패처(D-02)
   - 적재 트랜잭션이 커밋되면 커밋 리스너가 그 트랜잭션이 만든 행의 id로 출력을 시도합니다. 리스너가 놓친 행은 5초 주기 조회(`WHERE printed_at IS NULL AND id > :afterId ORDER BY id LIMIT :n`)가 찾습니다. 한 주기 안에서는 앞 묶음의 마지막 id 다음부터 찾으므로, 출력에 실패해 남은 행을 같은 주기에 다시 가져오지 않습니다.
   - 행마다 `SELECT … WHERE id = :id AND printed_at IS NULL FOR NO KEY UPDATE SKIP LOCKED`로 잠그고(JPA `PESSIMISTIC_WRITE`와 잠금 대기시간 -2를 Hibernate가 이렇게 바꿉니다. `FOR UPDATE`와 달리 외래 키 검사가 거는 `KEY SHARE` 잠금과 부딪히지 않습니다), 같은 트랜잭션에서 `printed_at = clock_timestamp()`를 채운 뒤 출력하고 커밋합니다. 기록을 출력보다 먼저 하므로, 기록이 실패하면 출력하지 않습니다. 출력이 실패하면 예외 종류와 상관없이 기록도 롤백합니다. 리스너, 주기 조회, 다른 인스턴스가 같은 행을 잡아도 하나만 출력합니다.
   - 출력한 뒤 커밋이 실패하거나 커밋하기 전에 프로세스가 멈추면 행 잠금이 풀리고 `printed_at`은 NULL로 남아, 다른 인스턴스가 다시 출력합니다. 이 구간에서만 중복 출력이 생길 수 있습니다(D-02).
3. 입금예정일 보강 스케줄러(D-01)
   - 1초마다 돌고, 묶음(기본 1,000행) 하나가 트랜잭션 하나입니다. 계산 결과는 엔티티에 기록하고, 커밋할 때 행마다 기본키로 갱신하는 UPDATE를 JDBC 배치로 보냅니다. 스케줄러 스레드는 둘이라 알림 출력의 주기 조회와 서로 기다리지 않습니다.
   - `revenue`에서 승인 행과 취소 행을 가리지 않고 `… WHERE deposit_status = 'PENDING' AND id > :afterId ORDER BY id LIMIT :n FOR NO KEY UPDATE SKIP LOCKED`로 가져와(보강 컬럼만 매핑한 JPA 엔티티 `DepositTargetEntity`, 상태는 부분 인덱스를 쓰도록 리터럴, 한 주기 안에서는 앞 묶음의 마지막 id 다음부터) `holiday`를 참고해 계산한 뒤 `deposit_date`, `deposit_status`, `deposit_calculated_at`을 채웁니다.
   - 계산은 기준일 다음 날부터 날짜를 하루씩 넘기며, 주말과 `holiday`에 있는 날을 건너뛰고 두 번째 영업일에서 멈춥니다. 공휴일 행이 없는 연도에 닿아도 기다리지 않고 같은 방식으로 셉니다(3.5절, E-11).
4. 지연 측정(S-01, D-06)
   - "적재 완료 → 콘솔 출력" 지연은 `first_sale_notification.printed_at − revenue.created_at`입니다. 추론: PostgreSQL의 `now()`는 트랜잭션 시작 시각이므로, `created_at`은 `clock_timestamp()`로 채워 실제 저장 시각에 가깝게 합니다. 커밋 시각과의 차이는 같은 트랜잭션의 남은 작업 시간뿐입니다.

## 6. 규모 추정

D-07의 예시처럼 하루 매출이 500만 건이라고 가정하면, `revenue`에는 1년에 약 18억 2,500만 행이 쌓입니다(5,000,000 × 365). 취소 행도 같은 테이블에 들어가므로 취소 비율만큼 더 늘어납니다. `first_sale_notification`은 사업장 30만 곳 기준 1년에 약 1억 950만 행입니다. 폴링 쿼리는 부분 인덱스만 보므로 이 크기와 상관없이 비용이 일정합니다. 테이블 자체의 크기 관리는 E-4에서 정했습니다.

## 7. 설계 선택

| ID | 쟁점 | 선택지와 트레이드오프 | 제안 | 결정 |
|---|---|---|---|---|
| E-1 | 원문과 채널별 필드를 어떻게 담을지 | A. `raw_payload` 하나(원문 전체, `card_number` 제외): 단순하고 원문 보존 원칙과 맞습니다. 공통 필드가 컬럼과 JSON 양쪽에 있게 됩니다. B. `channel_fields`(공통 필드 뺀 나머지)와 `raw_payload`를 따로 둠: 채널 필드를 꺼내기 쉽지만 같은 값이 두 번 저장됩니다. C. `channel_fields`만 둠: 중복이 없지만 원문을 그대로 남기지 않습니다. | A. 타입은 `jsonb`로 합니다. `jsonb`는 키 순서와 공백을 보존하지 않지만, 어차피 `card_number`를 빼므로 글자 그대로의 보존은 의미가 작고, 조회·인덱스가 가능합니다. | 결정: 제안대로(사용자, 2026-12-03) |
| E-2 | 알림 대기 행에 무엇을 담을지 | A. `revenue_id`만 두고, 출력할 때 매출·사업장을 조회해 문구를 만듦: 행이 작고, 문구 규칙을 바꾸면 출력 시점에 바로 반영됩니다. B. 출력할 문구 재료(상호명, 시각, 채널명, 금액)를 `payload`에 담음: 출력 때 조인이 없고, 메시지 큐를 도입하면 그대로 메시지 본문이 됩니다. | B. 메시지 큐를 검토 중이므로 아웃박스 패턴의 일반적인 형태(행에 메시지 본문 저장)를 따릅니다. | 결정: 제안대로(사용자, 2026-12-03) |
| E-3 | 알림 대기 행의 키 | A. 대리키 `id`와 UNIQUE(business_id, business_date): JPA 엔티티가 단순하고, 메시지 ID로 쓸 수 있습니다. B. 복합 기본키 (business_id, business_date): 컬럼과 인덱스가 하나씩 줄지만 JPA 매핑이 번거롭습니다. | A | 결정: 제안대로(사용자, 2026-12-03) |
| E-4 | 큰 테이블의 크기 관리 | A. 지금은 파티셔닝하지 않고, 확장 방안을 README에 적음: 유일 키의 의미가 그대로입니다. B. `business_date` 월 단위로 범위 파티셔닝: 오래된 데이터를 파티션 단위로 지울 수 있습니다. 대신 PostgreSQL은 파티션 키를 유일 제약에 넣어야 하므로 중복 판단 키에 `business_date`가 들어가고, 같은 거래가 다른 영업일로 오면 중복을 막지 못합니다. | A | 결정: 제안대로(사용자, 2026-12-03) |
| E-5 | 값 목록이 정해진 컬럼의 저장 방식 | A. `varchar`와 CHECK 제약: 값을 추가할 때 마이그레이션 하나면 되고 JPA의 문자열 enum 매핑과 잘 맞습니다. B. PostgreSQL enum 타입: 저장 공간이 작지만 값 추가·삭제가 번거롭고 JPA 매핑에 추가 설정이 필요합니다. C. 제약 없는 `varchar`: 잘못된 값을 DB가 막지 못합니다. | A. 단, `source`는 모르는 값도 받으므로 CHECK를 두지 않습니다. | 결정: 제안대로(사용자, 2026-12-03) |
| E-6 | 샘플 사업장과 공휴일 데이터를 넣는 방식 | A. 운영 마이그레이션에 함께 넣음: 단순하지만 샘플 사업장이 운영 DB에도 들어갑니다. B. 공휴일은 기준 데이터이므로 운영 마이그레이션에, 샘플 사업장은 로컬·테스트에서만 적용하는 Flyway 위치에 넣음: 운영과 샘플이 섞이지 않습니다. 설정이 하나 늘어납니다. C. 테스트 코드에서만 넣음: 로컬 실행에서는 상호명 대신 대체 문구가 나옵니다. | B. 공휴일은 출처를 확인한 2026년부터 넣고, 2027년은 출처를 확인한 뒤 추가합니다. | 결정: 제안대로(사용자, 2026-12-03). PR #7 리뷰의 지적에 따라, 2026년 말 영업일의 입금예정일이 2027년에 닿으므로 2027년 목록도 첫 마이그레이션에 넣습니다. |
| E-7 | 취소와, 같은 키로 뒤에 온 레코드를 어디에 둘지 | A. 같은 행의 상태를 바꾸고 `revenue_history`에 이력과 충돌 원문을 남김: 원문을 모두 남기지만, 취소 때 기존 행을 잠그고 갱신합니다. B. `revenue`에 `canceled_at`, `cancel_payload`를 둠: 테이블이 줄지만 충돌과 늦은 승인의 원문이 남지 않습니다. C. 상태만 바꿈: 취소 원문까지 잃습니다. D. 모든 취소를 클레임 테이블에 쌓음: 적재가 INSERT만으로 끝나고, 취소가 먼저 와도 두 원문이 모두 남습니다. 승인 저장 때 클레임을 확인해야 하고, 보강 스케줄러가 두 테이블을 처리합니다. | 처음에는 A를 제안했습니다. "단일 테이블"을 모든 레코드가 한 테이블에 있어야 한다는 뜻으로 읽었기 때문입니다. | 결정: D(사용자 제안, 2026-12-03). 사용자는 "단일 테이블"을 표준화된 한 가지 형태의 테이블로 담는다는 뜻으로 해석했습니다(S-17). 결정 변경(사용자, 2026-12-04): `revenue`와 `revenue_claim`은 컬럼이 거의 같았고, 취소에만 있는 속성이나 생애 주기가 없었습니다. 그래서 사용자가 `status` 컬럼을 둔 한 테이블로 합치기로 했습니다. E-10의 C(상태 이벤트 모델)를 APPROVED와 CANCELED로 좁힌 형태입니다. 같은 거래의 승인과 취소는 `status`가 다른 두 행이고, 적재는 여전히 INSERT만으로 끝나며, 도착 순서와 상관없이 두 원문이 남습니다. 기존 취소 행은 V4 마이그레이션이 옮겼습니다. V4는 같은 날 V1로 합쳤습니다(문서 머리말). 대신 알림 대기 행의 취소 확인이 승인까지 담은 큰 `revenue`를 보게 되어, 빈 통계로 만든 실행 계획의 비용이 다시 커졌습니다([LOAD_TEST](./LOAD_TEST.md) 5.1절). |
| E-8 | 같은 키, 같은 종류인데 내용이 다른 재전송 | A. 저장하지 않고 응답, 로그, 지표로만 드러냄: 단순합니다. 이 경우의 원문은 남지 않으며 README에 밝힙니다. B. 충돌 테이블에 원문을 남김: 원문 보존을 예외 없이 지키지만 테이블이 늡니다. | A | 결정: A(사용자, 2026-12-03) |
| E-9 | `revenue.status` 컬럼 | A. 뺌: 이 테이블에는 승인만 들어가므로 값이 항상 APPROVED입니다. B. 유지: 표준 포맷 필드를 그대로 두지만, 값이 하나뿐이고 취소만 있는 거래는 나타내지 못합니다. 현재 상태를 담으려고 갱신하면 INSERT만 하는 적재의 이점을 잃습니다. | A | 결정: A(사용자, 2026-12-03). 결정 변경(사용자, 2026-12-04): E-7의 변경으로 `revenue`에 승인과 취소가 함께 들어가므로 `status` 컬럼을 다시 둡니다(B). 값은 APPROVED와 CANCELED이고, 행을 갱신하지 않으므로 거래의 현재 상태가 아니라 그 행이 담은 레코드의 상태입니다. 유일 키 (source, source_txn_id, status)의 일부입니다. |
| E-10 | APPROVED, CANCELED가 아닌 `status`(예: 승인 대기) | A. 받지 않음: 그 레코드만 INVALID로 응답하고 지표로 셉니다. 의미를 모르는 상태를 추측해 저장하지 않습니다. B. 원문만 보관: 나중에 같은 키로 승인이 오면 상태 전이가 필요해집니다. C. 상태 이벤트 모델((source, source_txn_id, status)마다 한 행)로 일반화: 어떤 상태든 받지만 "같은 거래 = 한 행"이 바뀝니다. | A. 원천의 세부 상태(`card_status`, `settle_type`)는 `raw_payload`에 남습니다. 새 상태를 지원하려면 의미를 정한 뒤, 매출이면 `revenue`, 클레임이면 `claim_type`을 추가합니다. | 결정: A(사용자, 2026-12-03). 일단 단순하게 갑니다. 변경(사용자, 2026-12-04): E-7의 결정 변경으로 `revenue`가 C의 형태((source, source_txn_id, status)마다 한 행)가 되었습니다. 받는 값은 여전히 APPROVED와 CANCELED뿐이라 A는 그대로입니다. 새 상태를 지원하려면 의미를 정한 뒤 `ck_revenue_status`에 값을 추가합니다. |
| E-11 | 공휴일 데이터가 없는 연도에 닿는 입금예정일 계산 | A. 없는 날을 영업일로 보고 계산: 틀린 값이 오류 없이 DONE으로 저장됩니다. B. 계산하지 않고 WAITING_CALENDAR와 없던 연도를 적어 둠: 보정·추정하지 않는 원칙과 맞습니다. 폴링 인덱스에서 빠져 다른 행을 막지 않고, 보강 스케줄러가 주기마다 공휴일이 생긴 연도의 행만 다시 대기열로 돌립니다. 상태 값과 컬럼이 하나씩 늡니다. C. PENDING으로 두고 다시 시도: 상태는 늘지 않지만, `ORDER BY id LIMIT n` 조회에서 계산할 수 없는 행이 매번 대기열 맨 앞에 잡혀 뒤의 행을 막습니다. D. FAILED로 둠: 실패 행과 섞여, 공휴일을 넣은 뒤 어떤 행을 다시 돌릴지 가리기 어렵습니다. | B | 결정: B(PR #7 리뷰 P2 반영, 2026-12-03). 리뷰는 C도 함께 제안했지만, 대기열이 막히는 문제 때문에 B를 택했습니다. 처음에는 공휴일 마이그레이션의 한 번짜리 `UPDATE`로 되돌리게 했으나, 그 `UPDATE`와 동시에 대기 상태가 된 행을 놓친다는 2차 리뷰 지적에 따라 주기 작업으로 바꿨습니다. 결정 변경(사용자, 2026-12-04): A로 바꿨습니다. 해마다 공휴일을 넣는 일을 잊은 경우 하나만을 위해 상태 값, 컬럼, CHECK 제약, 부분 인덱스, 대기 행을 되돌리는 주기 작업을 두는 것은 이 과제에 과하다고 사용자가 판단했습니다. 그래서 WAITING_CALENDAR, `deposit_waiting_year`, `ck_revenue_deposit_waiting_year`, `ix_revenue_deposit_waiting_calendar`, 대기 행을 되돌리는 단계, 경고 로그, 지표의 `result` 태그를 뺐습니다. 지금은 `holiday`에 없는 평일을 영업일로 셉니다. 다음 연도 공휴일을 연말 전에 넣는 운영 규칙은 그대로입니다. 이 규칙을 놓치면 그 연도의 입금예정일은 주말만 빼고 계산되고, 이를 알리는 신호가 없습니다. 사용자는 이 한계를 받아들였습니다(3.5절). |
