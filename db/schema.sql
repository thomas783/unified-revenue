-- 통합 매출 적재 스키마의 최종 상태(제출용, 읽기 전용).
-- Flyway 마이그레이션 V1~V3(src/main/resources/db/migration)을 모두 적용한 결과와 같은 DDL을 한 파일에 모았다.
-- 애플리케이션은 이 파일을 실행하지 않는다. 스키마를 바꿀 때는 새 마이그레이션을 추가하고 이 파일도 함께 고친다.
-- 두 결과가 같은지는 SchemaTest가 카탈로그(컬럼, 제약, 인덱스, 시퀀스, 주석)를 비교해 확인한다.
-- 공휴일 데이터는 DDL이 아니므로 넣지 않았다(V2__insert_holidays_2026_2027.sql).
-- 설계 근거는 docs/09-erd.md에 있다. 모든 DDL은 IF NOT EXISTS로 작성해 다시 실행해도 같은 결과가 나온다.

-- 매출(승인). 표준 포맷의 status가 APPROVED인 레코드만 담는다(E-7, E-9).
CREATE SEQUENCE IF NOT EXISTS revenue_id_seq INCREMENT BY 50;

CREATE TABLE IF NOT EXISTS revenue (
    id                    bigint       NOT NULL DEFAULT nextval('revenue_id_seq'),
    business_id           bigint       NOT NULL,
    revenue_type          varchar(20)  NOT NULL,
    source                varchar(30)  NOT NULL,
    source_txn_id         varchar(100) NOT NULL,
    amount                bigint       NOT NULL,
    transacted_at         timestamptz  NOT NULL,
    business_date         date         NOT NULL,
    raw_payload           jsonb        NOT NULL,
    received_at           timestamptz  NOT NULL,
    created_at            timestamptz  NOT NULL DEFAULT clock_timestamp(),
    deposit_status        varchar(20)  NOT NULL DEFAULT 'PENDING',
    deposit_date          date,
    deposit_attempts      integer      NOT NULL DEFAULT 0,
    deposit_waiting_year  integer,
    deposit_calculated_at timestamptz,
    CONSTRAINT pk_revenue PRIMARY KEY (id),
    CONSTRAINT uk_revenue_source_txn UNIQUE (source, source_txn_id),
    CONSTRAINT ck_revenue_revenue_type CHECK (revenue_type IN ('CARD', 'DELIVERY_APP', 'ONLINE_SHOPPING')),
    CONSTRAINT ck_revenue_deposit_status CHECK (deposit_status IN ('PENDING', 'DONE', 'FAILED', 'WAITING_CALENDAR')),
    CONSTRAINT ck_revenue_deposit_date CHECK ((deposit_status = 'DONE') = (deposit_date IS NOT NULL)),
    CONSTRAINT ck_revenue_deposit_waiting_year CHECK ((deposit_status = 'WAITING_CALENDAR') = (deposit_waiting_year IS NOT NULL))
);

ALTER SEQUENCE revenue_id_seq OWNED BY revenue.id;

CREATE INDEX IF NOT EXISTS ix_revenue_deposit_pending
    ON revenue (id) WHERE deposit_status = 'PENDING';
CREATE INDEX IF NOT EXISTS ix_revenue_deposit_waiting_calendar
    ON revenue (deposit_waiting_year, id) WHERE deposit_status = 'WAITING_CALENDAR';

COMMENT ON TABLE revenue IS '매출(승인). 모든 채널의 승인 레코드를 같은 형태로 담는다.';
COMMENT ON COLUMN revenue.raw_payload IS '받은 레코드 원문에서 card_number를 뺀 것';
COMMENT ON COLUMN revenue.created_at IS '저장 시각. 적재 완료 시점의 근사값으로 알림 지연을 잰다.';
COMMENT ON COLUMN revenue.deposit_date IS '입금예정일. 별도 스케줄러가 business_date 기준 +2 영업일로 채운다.';
COMMENT ON COLUMN revenue.deposit_waiting_year IS 'WAITING_CALENDAR일 때, 공휴일 데이터가 없어 계산하지 못한 연도';

-- 클레임(취소). 표준 포맷의 status가 CANCELED인 레코드를 담는다.
-- 원거래와는 외래 키 없이 (source, source_txn_id)로 연결한다.
CREATE SEQUENCE IF NOT EXISTS revenue_claim_id_seq INCREMENT BY 50;

CREATE TABLE IF NOT EXISTS revenue_claim (
    id                    bigint       NOT NULL DEFAULT nextval('revenue_claim_id_seq'),
    claim_type            varchar(20)  NOT NULL,
    business_id           bigint       NOT NULL,
    revenue_type          varchar(20)  NOT NULL,
    source                varchar(30)  NOT NULL,
    source_txn_id         varchar(100) NOT NULL,
    amount                bigint       NOT NULL,
    transacted_at         timestamptz  NOT NULL,
    business_date         date         NOT NULL,
    raw_payload           jsonb        NOT NULL,
    received_at           timestamptz  NOT NULL,
    created_at            timestamptz  NOT NULL DEFAULT clock_timestamp(),
    deposit_status        varchar(20)  NOT NULL DEFAULT 'PENDING',
    deposit_date          date,
    deposit_attempts      integer      NOT NULL DEFAULT 0,
    deposit_waiting_year  integer,
    deposit_calculated_at timestamptz,
    CONSTRAINT pk_revenue_claim PRIMARY KEY (id),
    CONSTRAINT uk_revenue_claim_source_txn_type UNIQUE (source, source_txn_id, claim_type),
    CONSTRAINT ck_revenue_claim_claim_type CHECK (claim_type IN ('CANCEL')),
    CONSTRAINT ck_revenue_claim_revenue_type CHECK (revenue_type IN ('CARD', 'DELIVERY_APP', 'ONLINE_SHOPPING')),
    CONSTRAINT ck_revenue_claim_deposit_status CHECK (deposit_status IN ('PENDING', 'DONE', 'FAILED', 'WAITING_CALENDAR')),
    CONSTRAINT ck_revenue_claim_deposit_date CHECK ((deposit_status = 'DONE') = (deposit_date IS NOT NULL)),
    CONSTRAINT ck_revenue_claim_deposit_waiting_year CHECK ((deposit_status = 'WAITING_CALENDAR') = (deposit_waiting_year IS NOT NULL))
);

ALTER SEQUENCE revenue_claim_id_seq OWNED BY revenue_claim.id;

CREATE INDEX IF NOT EXISTS ix_revenue_claim_deposit_pending
    ON revenue_claim (id) WHERE deposit_status = 'PENDING';
CREATE INDEX IF NOT EXISTS ix_revenue_claim_deposit_waiting_calendar
    ON revenue_claim (deposit_waiting_year, id) WHERE deposit_status = 'WAITING_CALENDAR';

COMMENT ON TABLE revenue_claim IS '클레임(취소). 모든 채널의 취소 레코드를 같은 형태로 담는다.';
COMMENT ON COLUMN revenue_claim.deposit_date IS '차감(상계) 예정일. 입금예정일과 같은 규칙으로 계산한다.';

-- 첫 매출 알림 대기 행(트랜잭셔널 아웃박스). 사업장·영업일마다 한 행만 생긴다.
CREATE SEQUENCE IF NOT EXISTS first_sale_notification_id_seq INCREMENT BY 50;

CREATE TABLE IF NOT EXISTS first_sale_notification (
    id            bigint      NOT NULL DEFAULT nextval('first_sale_notification_id_seq'),
    business_id   bigint      NOT NULL,
    business_date date        NOT NULL,
    revenue_id    bigint      NOT NULL,
    payload       jsonb       NOT NULL,
    created_at    timestamptz NOT NULL DEFAULT clock_timestamp(),
    printed_at    timestamptz,
    CONSTRAINT pk_first_sale_notification PRIMARY KEY (id),
    CONSTRAINT uk_first_sale_business_date UNIQUE (business_id, business_date),
    CONSTRAINT fk_first_sale_revenue FOREIGN KEY (revenue_id) REFERENCES revenue (id)
);

ALTER SEQUENCE first_sale_notification_id_seq OWNED BY first_sale_notification.id;

CREATE INDEX IF NOT EXISTS ix_first_sale_unprinted
    ON first_sale_notification (id) WHERE printed_at IS NULL;

COMMENT ON TABLE first_sale_notification IS '첫 매출 알림 대기 행. 매출과 같은 트랜잭션에서 만들고, 디스패처가 출력한 뒤 printed_at을 채운다.';
COMMENT ON COLUMN first_sale_notification.payload IS '출력할 문구의 재료(상호명, 거래 시각, 채널 표시 이름, 금액)';

-- 사업장. 운영에는 이미 있는 테이블이라고 가정하고 같은 역할의 테이블을 둔다.
-- 매출과 클레임의 business_id에는 외래 키를 걸지 않는다(테이블에 없는 사업장의 레코드도 저장한다).
CREATE TABLE IF NOT EXISTS business (
    id   bigint       NOT NULL,
    name varchar(100) NOT NULL,
    CONSTRAINT pk_business PRIMARY KEY (id)
);

COMMENT ON TABLE business IS '사업장. 알림의 상호명을 가져온다.';

-- 공휴일(관공서 공휴일, 대체·임시공휴일과 선거일 포함). 입금예정일의 영업일 계산에 쓴다.
CREATE TABLE IF NOT EXISTS holiday (
    holiday_date date        NOT NULL,
    name         varchar(50) NOT NULL,
    CONSTRAINT pk_holiday PRIMARY KEY (holiday_date)
);

COMMENT ON TABLE holiday IS '관공서 공휴일. 어떤 연도의 행이 하나도 없으면 그 연도는 아직 적재되지 않은 것으로 본다.';
