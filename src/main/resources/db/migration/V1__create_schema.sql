-- 통합 매출 적재 스키마와 2026~2027년 공휴일.
-- 제출 전에 V1~V4로 나뉘어 있던 마이그레이션을 이 파일 하나로 합쳤다. 스키마를 바꿀 때는 새 버전 파일을 추가한다.
-- 설계 근거는 docs/ERD.md에 있다. 모든 DDL은 IF NOT EXISTS로 작성해 다시 실행해도 같은 결과가 나온다.

-- 매출. 승인과 취소를 같은 형태로 담고, 같은 거래의 승인과 취소는 status가 다른 두 행이다(E-7, E-9).
CREATE SEQUENCE IF NOT EXISTS revenue_id_seq INCREMENT BY 50;

CREATE TABLE IF NOT EXISTS revenue (
    id                    bigint       NOT NULL DEFAULT nextval('revenue_id_seq'),
    business_id           bigint       NOT NULL,
    revenue_type          varchar(20)  NOT NULL,
    source                varchar(30)  NOT NULL,
    source_txn_id         varchar(100) NOT NULL,
    status                varchar(20)  NOT NULL,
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
    CONSTRAINT uk_revenue_source_txn_status UNIQUE (source, source_txn_id, status),
    CONSTRAINT ck_revenue_status CHECK (status IN ('APPROVED', 'CANCELED')),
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

COMMENT ON TABLE revenue IS '매출. 모든 채널의 승인과 취소 레코드를 같은 형태로 담고, 같은 거래의 승인과 취소는 status가 다른 두 행이다.';
COMMENT ON COLUMN revenue.status IS '표준 포맷의 status(APPROVED, CANCELED). 유일 키(source, source_txn_id, status)의 일부다.';
COMMENT ON COLUMN revenue.raw_payload IS '받은 레코드 원문에서 card_number를 뺀 것';
COMMENT ON COLUMN revenue.created_at IS '저장 시각. 적재 완료 시점의 근사값으로 알림 지연을 잰다.';
COMMENT ON COLUMN revenue.deposit_date IS '입금예정일. 취소 행에서는 차감(상계) 예정일이다. 별도 스케줄러가 business_date 기준 +2 영업일로 채운다.';
COMMENT ON COLUMN revenue.deposit_waiting_year IS 'WAITING_CALENDAR일 때, 공휴일 데이터가 없어 계산하지 못한 연도';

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
-- 매출의 business_id에는 외래 키를 걸지 않는다(테이블에 없는 사업장의 레코드도 저장한다).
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

-- 2026년과 2027년 관공서 공휴일.
-- 2026년: docs/DOMAIN_NOTES.md T03 (인사혁신처 2026-04-29 보도자료로 노동절·제헌절 공휴일 지정을 반영)
-- 2027년: 우주항공청 「2027년 월력요항」(2026-06-29 발표)과 한국천문연구원 천문우주지식정보 달력자료(2027)
-- 다음 연도는 연말 전에 새 마이그레이션으로 추가한다(docs/ERD.md 3.5절, E-11).

INSERT INTO holiday (holiday_date, name) VALUES
    ('2026-01-01', '1월 1일'),
    ('2026-02-16', '설날 연휴'),
    ('2026-02-17', '설날'),
    ('2026-02-18', '설날 연휴'),
    ('2026-03-01', '3·1절'),
    ('2026-03-02', '대체공휴일(3·1절)'),
    ('2026-05-01', '노동절'),
    ('2026-05-05', '어린이날'),
    ('2026-05-24', '부처님오신날'),
    ('2026-05-25', '대체공휴일(부처님오신날)'),
    ('2026-06-03', '전국동시지방선거'),
    ('2026-06-06', '현충일'),
    ('2026-07-17', '제헌절'),
    ('2026-08-15', '광복절'),
    ('2026-08-17', '대체공휴일(광복절)'),
    ('2026-09-24', '추석 연휴'),
    ('2026-09-25', '추석'),
    ('2026-09-26', '추석 연휴'),
    ('2026-10-03', '개천절'),
    ('2026-10-05', '대체공휴일(개천절)'),
    ('2026-10-09', '한글날'),
    ('2026-12-25', '기독탄신일'),
    ('2027-01-01', '1월 1일'),
    ('2027-02-06', '설날 연휴'),
    ('2027-02-07', '설날'),
    ('2027-02-08', '설날 연휴'),
    ('2027-02-09', '대체공휴일(설날)'),
    ('2027-03-01', '3·1절'),
    ('2027-05-01', '노동절'),
    ('2027-05-03', '대체공휴일(노동절)'),
    ('2027-05-05', '어린이날'),
    ('2027-05-13', '부처님오신날'),
    ('2027-06-06', '현충일'),
    ('2027-07-17', '제헌절'),
    ('2027-07-19', '대체공휴일(제헌절)'),
    ('2027-08-15', '광복절'),
    ('2027-08-16', '대체공휴일(광복절)'),
    ('2027-09-14', '추석 연휴'),
    ('2027-09-15', '추석'),
    ('2027-09-16', '추석 연휴'),
    ('2027-10-03', '개천절'),
    ('2027-10-04', '대체공휴일(개천절)'),
    ('2027-10-09', '한글날'),
    ('2027-10-11', '대체공휴일(한글날)'),
    ('2027-12-25', '기독탄신일'),
    ('2027-12-27', '대체공휴일(기독탄신일)')
ON CONFLICT (holiday_date) DO NOTHING;
