// 막 켜진 JVM의 첫 요청 비용을 잰다.
// burst: 기동 직후 식사 저장 10건을 동시에 보낸다(합류 직후 저장이 한꺼번에 몰린 장면).
// 이어서 고정 도착률 RATE로 식사 저장·하루 식사 조회·하루 요약을 섞는다. s0(0~10초), s1(10~30초), s2(30~60초).
import http from 'k6/http';
import { Counter } from 'k6/metrics';
import { SharedArray } from 'k6/data';

const BASE = __ENV.BASE || 'http://ps-h1:8080';
const RATE = Number(__ENV.RATE || 10);
const data = JSON.parse(open('/users.json'));
const users = new SharedArray('u', () => data.users);
const foodIds = data.foodIds;
const slow = new Counter('slow');

const scenarios = {
  burst: { executor: 'per-vu-iterations', vus: 10, iterations: 1, maxDuration: '60s', exec: 'burst' },
};
const thresholds = { 'http_req_duration{scenario:burst}': ['max>=0'], 'http_req_failed{scenario:burst}': ['rate>=0'] };
const phases = [['s0', 0, 10], ['s1', 10, 20], ['s2', 30, 30]];
for (const [name, start, dur] of phases) {
  // 동시 저장이 모두 끝난 뒤에 시작하도록 burst의 최대 시간보다 뒤가 아니라, 바로 뒤에 붙인다(겹치면 그만큼 경합이 커진다)
  scenarios[name] = { executor: 'constant-arrival-rate', rate: RATE, timeUnit: '1s', duration: `${dur}s`,
    startTime: `${start + Number(__ENV.GAP || 2)}s`, preAllocatedVUs: 50, maxVUs: 400, gracefulStop: '60s', exec: 'mixed' };
  for (const op of ['meal_post', 'meals_get', 'summary']) {
    thresholds[`http_req_duration{scenario:${name},op:${op}}`] = ['max>=0'];
    thresholds[`slow{scenario:${name},op:${op}}`] = ['count>=0'];
    thresholds[`http_req_failed{scenario:${name},op:${op}}`] = ['rate>=0'];
  }
}
export const options = { scenarios, thresholds, summaryTrendStats: ['min', 'med', 'p(95)', 'p(99)', 'max', 'count'] };

function uuid() {
  const h = '0123456789abcdef'; let s = '';
  for (let i = 0; i < 32; i++) s += h[Math.floor(Math.random() * 16)];
  return `${s.slice(0, 8)}-${s.slice(8, 12)}-4${s.slice(13, 16)}-a${s.slice(17, 20)}-${s.slice(20)}`;
}

function save(u, op) {
  return http.post(`${BASE}/api/v1/meals`, JSON.stringify({ clientUuid: uuid(), clientRevision: 1,
    eatenAt: new Date().toISOString().replace('Z', '+00:00'), mealType: 'LUNCH',
    items: [{ foodId: foodIds[Math.floor(Math.random() * foodIds.length)], grams: 200 }] }),
    { headers: { Authorization: `Bearer ${u.access}`, 'Content-Type': 'application/json' }, tags: { op } });
}

export function burst() { save(users[__VU % users.length], 'meal_post'); }

export function mixed() {
  const u = users[Math.floor(Math.random() * users.length)];
  const auth = { Authorization: `Bearer ${u.access}` };
  const today = new Date(Date.now() + 9 * 3600 * 1000).toISOString().slice(0, 10);
  const p = Math.random();
  let op; let r;
  if (p < 1 / 3) { op = 'meal_post'; r = save(u, op); }
  else if (p < 2 / 3) { op = 'meals_get'; r = http.get(`${BASE}/api/v1/meals?date=${today}`, { headers: auth, tags: { op } }); }
  else { op = 'summary'; r = http.get(`${BASE}/api/v1/daily-summaries/${today}`, { headers: auth, tags: { op } }); }
  if (r.timings.duration > 300) slow.add(1, { op });
}

export function handleSummary(d) { return { '/out/summary.json': JSON.stringify(d) }; }
