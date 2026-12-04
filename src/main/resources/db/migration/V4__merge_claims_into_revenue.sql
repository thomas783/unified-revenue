-- 승인과 취소를 한 테이블(revenue)에 담는다. 같은 거래의 승인과 취소는 status가 다른 두 행이 된다.
-- 두 테이블의 컬럼이 같아 나눠 둘 이점이 없다고 보고 결정을 바꿨다(docs/ERD.md E-7, 2026-12-04).
-- 다시 실행해도 같은 결과가 나오도록, 제약은 있을 때만 바꾸고 revenue_claim은 남아 있을 때만 옮긴다.

ALTER TABLE revenue ADD COLUMN IF NOT EXISTS status varchar(20) NOT NULL DEFAULT 'APPROVED';
ALTER TABLE revenue ALTER COLUMN status DROP DEFAULT;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'revenue'::regclass AND conname = 'ck_revenue_status') THEN
        ALTER TABLE revenue ADD CONSTRAINT ck_revenue_status CHECK (status IN ('APPROVED', 'CANCELED'));
    END IF;
    IF EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'revenue'::regclass AND conname = 'uk_revenue_source_txn') THEN
        ALTER TABLE revenue DROP CONSTRAINT uk_revenue_source_txn;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'revenue'::regclass AND conname = 'uk_revenue_source_txn_status') THEN
        ALTER TABLE revenue ADD CONSTRAINT uk_revenue_source_txn_status UNIQUE (source, source_txn_id, status);
    END IF;
    IF to_regclass('revenue_claim') IS NOT NULL THEN
        -- id는 revenue의 시퀀스에서 새로 받는다. 두 테이블의 시퀀스가 따로라 id가 겹칠 수 있기 때문이다.
        INSERT INTO revenue (business_id, revenue_type, source, source_txn_id, status, amount, transacted_at, business_date,
                             raw_payload, received_at, created_at, deposit_status, deposit_date, deposit_attempts,
                             deposit_waiting_year, deposit_calculated_at)
        SELECT business_id, revenue_type, source, source_txn_id, 'CANCELED', amount, transacted_at, business_date,
               raw_payload, received_at, created_at, deposit_status, deposit_date, deposit_attempts,
               deposit_waiting_year, deposit_calculated_at
        FROM revenue_claim
        ORDER BY id
        ON CONFLICT (source, source_txn_id, status) DO NOTHING;
        DROP TABLE revenue_claim;
    END IF;
END
$$;

COMMENT ON TABLE revenue IS '매출. 모든 채널의 승인과 취소 레코드를 같은 형태로 담고, 같은 거래의 승인과 취소는 status가 다른 두 행이다.';
COMMENT ON COLUMN revenue.status IS '표준 포맷의 status(APPROVED, CANCELED). 유일 키(source, source_txn_id, status)의 일부다.';
COMMENT ON COLUMN revenue.deposit_date IS '입금예정일. 취소 행에서는 차감(상계) 예정일이다. 별도 스케줄러가 business_date 기준 +2 영업일로 채운다.';

-- 옮긴 뒤 통계를 바로 갱신한다. 빈 통계로 만든 실행 계획이 큰 테이블을 훑는 채로 남지 않게 하려는 것이다(docs/LOAD_TEST.md 5.1절).
ANALYZE revenue;
