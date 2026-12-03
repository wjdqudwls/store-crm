// 동시 부하 시험: 고객 검색(GET /customers?name=)과 판매 저장(POST /sales)을 섞어 보낸다 (NFR-01·02).
//
// 준비 (연습용 DB에서만 돌린다. 판매가 실제로 쌓인다)
//   1. 빈 MariaDB를 만들고 SPRING_PROFILES_ACTIVE=seed 로 앱을 띄워 더미 데이터(고객 5천·판매 2만)를 넣는다.
//   2. 앱을 seed 없이 다시 띄운다. 커넥션 지표를 보려면
//      MANAGEMENT_ENDPOINTS_WEB_EXPOSURE_INCLUDE=health,metrics 를 더한다 (로컬 시험용, 배포에서는 열지 않는다).
//
// 실행 (k6는 로컬에만 설치: brew install k6)
//   STORE_PASSWORD=<매장 계정 처음 비밀번호> k6 run -e VUS=20 -e DURATION=2m perf/k6/mixed-load.js
//   선택: -e BASE_URL=http://localhost:8080  -e THINK=1 (요청 사이 쉬는 초)  -e SALE_RATIO=0.3 (판매 비율)
//
// 비밀번호는 환경변수로만 받는다 (NFR-06). 이름은 더미 데이터와 같은 가상 조합이다 (NFR-07).
import http from 'k6/http';
import { check, sleep } from 'k6';
import exec from 'k6/execution';
import { Counter, Rate, Trend } from 'k6/metrics';

const BASE = __ENV.BASE_URL || 'http://localhost:8080';
const API = `${BASE}/api/v1`;
const VUS = Number(__ENV.VUS || 20);
const DURATION = __ENV.DURATION || '2m';
const THINK = Number(__ENV.THINK === undefined ? 1 : __ENV.THINK);
const SALE_RATIO = Number(__ENV.SALE_RATIO || 0.3);
const STORES = ['store-gn01', 'store-hd01'];

const FAMILY = ['김', '이', '박', '최', '정', '강', '조', '윤', '장', '임', '한', '오', '서', '신', '권'];
const GIVEN = ['가온', '나래', '다온', '라온', '마루', '바다', '사랑', '아름', '하늘', '도윤', '서준', '지우', '하준'];

const searchDuration = new Trend('search_duration', true);
const saleDuration = new Trend('sale_duration', true);
const searchCount = new Counter('search_ok');
const saleCount = new Counter('sale_ok');
const errors = new Rate('errors');
const hikariPending = new Trend('hikari_pending');
const hikariActive = new Trend('hikari_active');

export const options = {
  scenarios: {
    mixed: { executor: 'constant-vus', exec: 'mixed', vus: VUS, duration: DURATION },
    // 커넥션 풀을 0.5초마다 읽는다. metrics를 열지 않았으면 아무것도 기록하지 않는다
    monitor: { executor: 'constant-vus', exec: 'monitor', vus: 1, duration: DURATION },
  },
  summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)', 'max'],
};

const json = { 'Content-Type': 'application/json' };
const pick = (list) => list[Math.floor(Math.random() * list.length)];

function must(res, what) {
  if (res.status !== 200) {
    exec.test.abort(`준비 실패: ${what} status=${res.status}`);
  }
  return res.json();
}

export function setup() {
  const password = __ENV.STORE_PASSWORD;
  if (!password) {
    exec.test.abort('STORE_PASSWORD 환경변수가 필요합니다');
  }
  const stores = STORES.map((loginId) => {
    const body = JSON.stringify({ loginId, password });
    const token = must(http.post(`${API}/auth/login`, body, { headers: json }), 'login').accessToken;
    const auth = { headers: { Authorization: `Bearer ${token}` } };
    const me = must(http.get(`${API}/me`, auth), 'me');
    const staffIds = must(http.get(`${API}/stores/${me.storeId}/staff`, auth), 'staff')
      .filter((s) => s.staffCode !== null)
      .map((s) => s.id);
    return { token, staffIds };
  });
  const auth = { headers: { Authorization: `Bearer ${stores[0].token}` } };
  // 판매를 몇 사람에게 몰지 않도록 고객 전체를 모은다. 이름 없이는 검색이 빈 목록이라 성씨마다 끝 쪽까지 읽는다
  const uniqueIds = new Set(); // 검색은 이름 중간도 맞아서 같은 고객이 겹쳐 나온다
  for (const family of FAMILY) {
    for (let page = 0; ; page++) {
      const url = `${API}/customers?name=${encodeURIComponent(family)}&page=${page}&size=100`;
      const found = must(http.get(url, auth), 'customers').content;
      found.forEach((c) => uniqueIds.add(c.id));
      if (found.length < 100) {
        break;
      }
    }
  }
  const customerIds = Array.from(uniqueIds);
  const products = must(http.get(`${API}/products?keyword=SEED&size=50`, auth), 'products').content;
  const skus = [];
  products.forEach((p) => p.skus.forEach((s) => skus.push({ id: s.skuId, price: p.listPrice })));
  if (!skus.length || !customerIds.length || stores.some((s) => !s.staffIds.length)) {
    exec.test.abort('준비 실패: 더미 데이터(상품·직원·고객)가 없습니다');
  }
  console.log(`준비 끝 customers=${customerIds.length} skus=${skus.length}`);
  return { stores, skus, customerIds };
}

export function mixed(data) {
  const store = data.stores[exec.vu.idInTest % data.stores.length];
  if (Math.random() < SALE_RATIO) {
    sell(store, data.skus, data.customerIds);
  } else {
    search(store);
  }
  if (THINK > 0) {
    sleep(THINK);
  }
}

function search(store) {
  // 이름 앞 2글자(성+이름 첫 글자) 검색, 20건
  const keyword = pick(FAMILY) + pick(GIVEN).charAt(0);
  const res = http.get(`${API}/customers?name=${encodeURIComponent(keyword)}&size=20`, {
    headers: { Authorization: `Bearer ${store.token}` },
    tags: { name: 'search' },
  });
  searchDuration.add(res.timings.duration);
  const ok = check(res, { '검색 200': (r) => r.status === 200 });
  errors.add(!ok);
  if (ok) {
    searchCount.add(1);
  }
}

function sell(store, skus, customerIds) {
  const lines = [];
  for (let i = 0, n = 1 + Math.floor(Math.random() * 3); i < n; i++) {
    const sku = pick(skus);
    lines.push({ skuId: sku.id, qty: 1, lineAmount: sku.price });
  }
  const body = JSON.stringify({ sellerStaffId: pick(store.staffIds), customerId: pick(customerIds), lines });
  const res = http.post(`${API}/sales`, body, {
    headers: { ...json, Authorization: `Bearer ${store.token}`, 'Idempotency-Key': crypto.randomUUID() },
    tags: { name: 'sale' },
  });
  saleDuration.add(res.timings.duration);
  const ok = check(res, { '판매 201': (r) => r.status === 201 });
  errors.add(!ok);
  if (ok) {
    saleCount.add(1);
  }
}

export function monitor() {
  const read = (metric, trend) => {
    const res = http.get(`${BASE}/actuator/metrics/${metric}`, { tags: { name: 'monitor' } });
    if (res.status === 200) {
      trend.add(res.json('measurements.0.value'));
    }
  };
  read('hikaricp.connections.pending', hikariPending);
  read('hikaricp.connections.active', hikariActive);
  sleep(0.5);
}
