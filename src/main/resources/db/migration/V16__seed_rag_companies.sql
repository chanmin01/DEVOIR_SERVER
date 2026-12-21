INSERT INTO companies (
    name,
    normalized_name,
    source,
    created_at
)
SELECT
    seed.company_name,
    seed.normalized_name,
    'USER',
    CURRENT_TIMESTAMP
FROM (
         SELECT '삼성전자' AS company_name, '삼성전자' AS normalized_name
         UNION ALL SELECT 'SK하이닉스', 'sk하이닉스'
         UNION ALL SELECT '현대자동차', '현대자동차'
         UNION ALL SELECT 'KB국민은행', 'kb국민은행'
         UNION ALL SELECT '신한은행', '신한은행'
         UNION ALL SELECT '미래에셋증권', '미래에셋증권'
         UNION ALL SELECT '한국투자증권', '한국투자증권'
         UNION ALL SELECT '네이버', '네이버'
         UNION ALL SELECT '카카오', '카카오'
         UNION ALL SELECT '쿠팡', '쿠팡'
     ) seed
WHERE NOT EXISTS (
    SELECT 1
    FROM companies existing
    WHERE existing.normalized_name = seed.normalized_name
);