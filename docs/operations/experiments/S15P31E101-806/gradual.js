// 단계적 합류(MR !625)를 받는 새 슬롯 B만 잰다. 기존 슬롯 A는 이미 데워져 있으므로 재지 않는다.
// 전체 도착률 TOTAL 가운데 B가 받는 몫을 scale-out.sh와 같은 순서로 올린다.
// g10: 10% 6초, g25: 25% 6초, g50a: 50% 12~30초, g50b: 50% 30~60초.
import http from 'k6/http';
import { Counter } from 'k6/metrics';
import { SharedArray } from 'k6/data';

const BASE = __ENV.BASE || 'http://ps-h1:8080';
const TOTAL = Number(__ENV.TOTAL || 20);
const STEP = Number(__ENV.STEP || 6);
const data = JSON.parse(open('/users.json'));
const users = new SharedArray('u', () => data.users);
const foodIds = data.foodIds;
const slow = new Counter('slow');

const phases = [['g10', 0.10, 0, STEP], ['g25', 0.25, STEP, STEP], ['g50a', 0.5, 2 * STEP, 30 - 2 * STEP], ['g50b', 0.5, 30, 30]];
const scenarios = {};
const thresholds = {};
for (const [name, share, start, dur] of phases) {
  // 소수 도착률을 표현하려고 10초 단위로 센다
  scenarios[name] = { executor: 'constant-arrival-rate', rate: Math.round(TOTAL * share * 10), timeUnit: '10s',
    duration: `${dur}s`, startTime: `${start}s`, preAllocatedVUs: 50, maxVUs: 400, gracefulStop: '60s', exec: 'mixed' };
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
