-- 과제 샘플의 사업장 상호명. 로컬 실행과 테스트(local 프로파일)에서만 적용한다(docs/09-erd.md E-6).
-- 운영에는 사업장 테이블이 이미 채워져 있다고 가정하므로 운영 마이그레이션 위치(db/migration)에 두지 않는다.

INSERT INTO business (business_id, name) VALUES
    (1001, '맛집식당'),
    (1002, '동네분식'),
    (1003, '한강치킨')
ON CONFLICT (business_id) DO UPDATE SET name = EXCLUDED.name;
