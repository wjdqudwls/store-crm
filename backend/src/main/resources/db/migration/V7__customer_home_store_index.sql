-- 고객 목록(CUS-01): 이름 없이 내 매장 고객을 볼 때 home_store_id로 거른다.
-- 정렬은 customer_summary.last_visit_at(최근순)이라 매장의 고객 수천 명만 정렬하면 된다.
CREATE INDEX idx_customer_home_store ON customer (home_store_id);
