-- business 테이블의 기본키 이름을 business_id에서 id로 바꾼다.
-- 다른 테이블의 business_id는 사업장을 가리키는 참조 컬럼이므로 그대로 둔다.
-- 컬럼이 아직 business_id일 때만 바꿔, 다시 실행해도 같은 결과가 나온다.
DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = current_schema()
          AND table_name = 'business'
          AND column_name = 'business_id'
    ) THEN
        ALTER TABLE business RENAME COLUMN business_id TO id;
    END IF;
END
$$;
