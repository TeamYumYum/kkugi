// 1년 치 기록이 있는 회원 200명이 번갈아 식사를 저장한다.
import http from 'k6/http';
import exec from 'k6/execution';
import { check } from 'k6';

const BASE = __ENV.BASE || 'http://127.0.0.1:18080';
const TOKENS = JSON.parse(open('./tokens.json'));
export const options = {
  scenarios: { meal: { executor: 'constant-arrival-rate', rate: 50, timeUnit: '1s', duration: __ENV.DUR || '25s', preAllocatedVUs: 100, maxVUs: 800 } },
  thresholds: { http_req_failed: ['rate==0'] },
  summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)', 'max', 'count'],
};

function uuid() {
  const h = Array.from({ length: 32 }, () => Math.floor(Math.random() * 16).toString(16)).join('');
  return `${h.slice(0, 8)}-${h.slice(8, 12)}-4${h.slice(13, 16)}-a${h.slice(17, 20)}-${h.slice(20)}`;
}

export default function () {
  const i = exec.scenario.iterationInTest;
  const token = TOKENS[Math.floor(Math.random() * TOKENS.length)];
  const body = { clientUuid: uuid(), clientRevision: 1, eatenAt: new Date(Date.now() - 1000).toISOString().replace('Z', '+00:00'),
    mealType: 'LUNCH', items: [{ foodId: 100 + (i % 300), grams: 200 }] };
  const r = http.post(`${BASE}/api/v1/meals`, JSON.stringify(body), { headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' } });
  check(r, { ok: (x) => x.status < 300 });
}
