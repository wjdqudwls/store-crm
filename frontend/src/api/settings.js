import { http, notConnected } from './http'

/**
 * 등급 기준·후속 연락 설정 API 겉껍데기. 화면은 이 파일만 부른다.
 * 가짜 데이터(데모·개발)는 ./fake/settings.js, 실서버는 http. 서버에 연결한 함수부터 real 쪽을 채운다 (12단계).
 * 아래 식은 real 빌드에서 상수로 풀려 가짜 코드가 빠진다 (api/mode.js).
 */
const fake = import.meta.env.VITE_API_MODE !== 'real' ? () => import('./fake/settings') : null

/** GET /grade-policy → 지금 기준·할인율 + 예약된 다음 기준(next) (03 4.12) */
export const getGradePolicy = () =>
  fake ? fake().then((m) => m.getGradePolicy()) : http.get('/grade-policy')

/** GET /grade-policy/versions (본사만) → [{version, appliesFrom}] 최신순 */
export const getGradeVersions = () =>
  fake ? fake().then((m) => m.getGradeVersions()) : http.get('/grade-policy/versions')

/** POST /grade-policy (본사만): { amountRules, ticketRules, gradeCuts } */
export const createGradePolicy = (body) =>
  fake ? fake().then((m) => m.createGradePolicy(body)) : http.post('/grade-policy', body)

/** PUT /grade-discounts (본사만): [{grade, rate}], 바로 적용 */
export const saveDiscounts = (list) =>
  fake ? fake().then((m) => m.saveDiscounts(list)) : http.put('/grade-discounts', list)

/** 정기 산정 수동 실행은 서버에 없다 (B3-4 제외). 데모에서만 탭이 보인다 */
export const runPeriodic = () =>
  fake ? fake().then((m) => m.runPeriodic()) : notConnected('runPeriodic')

/** GET /follow-up-rules: [{id,name,amount,unit,promotional,enabled}] (03 3.3) */
export const getFollowUpRules = () =>
  fake ? fake().then((m) => m.getFollowUpRules()) : http.get('/follow-up-rules')

/** PUT /follow-up-rules (본사만). 목록에 없는 단계는 서버가 끈다. 이후 구매부터 적용 */
export const saveFollowUpRules = (list) =>
  fake ? fake().then((m) => m.saveFollowUpRules(list)) : http.put('/follow-up-rules', list)
