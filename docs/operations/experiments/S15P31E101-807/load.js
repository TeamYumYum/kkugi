// S15P31E101-807 장애·배포 실험 부하. 도착률을 고정하는 열린 모델이다. 실행 스크립트가 멈출 때까지 계속 보낸다.
//   mixed : 식사 저장·하루 식사 조회·하루 요약을 1/3씩 섞어 MIXED_RPS(기본 20)로 보낸다. 806 gradual.js의 mixed와 같은 비율이다
//   ai_new: 새 경로. POST .../ai/jobs로 등록하고 2초 간격으로 GET .../ai/jobs/{id}를 끝날 때까지 본다.
//           등록 응답을 못 받으면(연결 오류, 502, 504) 같은 clientRequestId로 다시 보낸다
//   ai_old: 기존 경로(구버전 앱). POST .../ai 한 번을 보내고 응답을 기다린다
// AI 반복은 가짜 AI의 /admin/control이 stop이면 더 시작하지 않는다. 실행 스크립트가 부하를 끝내기 전에 켜서 진행 중인 추천을 마무리하게 한다.
// 요청마다 op 태그를 붙이고, 원자료는 k6 CSV 출력(요청마다 한 줄)으로 남긴다.
import http from 'k6/http';
import exec from 'k6/execution';
import { sleep } from 'k6';
import { Counter } from 'k6/metrics';

const BASE = __ENV.BASE || 'http://nginx';
const CONTROL = __ENV.CONTROL || 'http://ai:8000/admin/control';
const MIXED_RPS = Number(__ENV.MIXED_RPS || 20);
const NEW_PER_MIN = Number(__ENV.NEW_PER_MIN || 6);
const OLD_PER_MIN = Number(__ENV.OLD_PER_MIN || 3);
const DURATION = __ENV.DURATION || '30m';
const POLL_LIMIT_SEC = Number(__ENV.POLL_LIMIT_SEC || 420);
const data = JSON.parse(open('/users.json'));
const API = `${BASE}/api/v1/routine-recommendations/ai`;

const jobOutcome = new Counter('job_outcome');
const registerRetry = new Counter('register_retry');

const scenarios = {
  mixed: { executor: 'constant-arrival-rate', rate: MIXED_RPS, timeUnit: '1s', duration: DURATION,
    preAllocatedVUs: 40, maxVUs: 400, gracefulStop: '0s', exec: 'mixed' },
};
if (NEW_PER_MIN > 0) {
  scenarios.ai_new = { executor: 'constant-arrival-rate', rate: NEW_PER_MIN, timeUnit: '1m', duration: DURATION,
    preAllocatedVUs: 20, maxVUs: 200, gracefulStop: '0s', exec: 'aiNew' };
}
if (OLD_PER_MIN > 0) {
  scenarios.ai_old = { executor: 'constant-arrival-rate', rate: OLD_PER_MIN, timeUnit: '1m', duration: DURATION,
    preAllocatedVUs: 10, maxVUs: 100, gracefulStop: '0s', exec: 'aiOld' };
}
export const options = {
  scenarios,
  summaryTrendStats: ['med', 'p(95)', 'p(99)', 'max', 'count'],
  thresholds: { 'job_outcome': ['count>=0'], 'register_retry': ['count>=0'] },
};

function uuid() {
  const h = '0123456789abcdef'; let s = '';
  for (let i = 0; i < 32; i++) s += h[Math.floor(Math.random() * 16)];
  return `${s.slice(0, 8)}-${s.slice(8, 12)}-4${s.slice(13, 16)}-a${s.slice(17, 20)}-${s.slice(20)}`;
}

function headers(u) {
  return { Authorization: `Bearer ${u.access}`, 'Content-Type': 'application/json' };
}

export function mixed() {
  const users = data.meal;
  const u = users[Math.floor(Math.random() * users.length)];
  const today = new Date(Date.now() + 9 * 3600 * 1000).toISOString().slice(0, 10);
  const p = Math.random();
  if (p < 1 / 3) {
    http.post(`${BASE}/api/v1/meals`, JSON.stringify({ clientUuid: uuid(), clientRevision: 1,
      eatenAt: new Date(Date.now() - 60000).toISOString().replace('Z', '+00:00'), mealType: 'LUNCH',
      items: [{ foodId: data.foodIds[Math.floor(Math.random() * data.foodIds.length)], grams: 200 }] }),
    { headers: headers(u), tags: { op: 'meal_post' } });
  } else if (p < 2 / 3) {
    http.get(`${BASE}/api/v1/meals?date=${today}`, { headers: headers(u), tags: { op: 'meals_get' } });
  } else {
    http.get(`${BASE}/api/v1/daily-summaries/${today}`, { headers: headers(u), tags: { op: 'summary' } });
  }
}

// 설문은 서버 검증을 통과하는 가장 단순한 모양이다. 자유 입력은 넣지 않는다
function survey() {
  return { timesPerWeek: 3, style: 'ANY', goal: 'HEALTH', focusBodyParts: [], excludedBodyParts: [],
    discomfortAreas: [], sessionLength: 'UP_TO_30', experience: 'NONE' };
}

function stopped() {
  const r = http.get(CONTROL, { tags: { op: 'control' } });
  return r.status === 200 && r.json().stop === true;
}

function noResponse(r) {
  return r.status === 0 || r.status === 502 || r.status === 504;
}

export function aiNew() {
  if (stopped()) return;
  // 반복 번호로 회원을 돌려 쓴다. 같은 회원이 겹치면 409가 나고, 정상 응답으로 따로 센다
  const users = data.new;
  const u = users[exec.scenario.iterationInTest % users.length];
  const body = Object.assign({ clientRequestId: uuid() }, survey());
  let r;
  for (let attempt = 0; attempt < 6; attempt++) {
    r = http.post(`${API}/jobs`, JSON.stringify(body), { headers: headers(u), tags: { op: 'job_post' }, timeout: '30s' });
    if (!noResponse(r)) break;
    registerRetry.add(1);
    sleep(1);
  }
  if (r.status !== 202) {
    jobOutcome.add(1, { path: 'new', outcome: `register_${r.status}` });
    return;
  }
  const jobId = r.json().data.jobId;
  console.log(`JOB new member=${u.memberIndex} job=${jobId} crid=${body.clientRequestId}`);
  const deadline = Date.now() + POLL_LIMIT_SEC * 1000;
  while (Date.now() < deadline) {
    sleep(2);
    const g = http.get(`${API}/jobs/${jobId}`, { headers: headers(u), tags: { op: 'job_get', name: 'job_get' } });
    if (g.status === 200) {
      const st = g.json().data.status;
      if (st === 'SUCCEEDED' || st === 'FAILED') {
        jobOutcome.add(1, { path: 'new', outcome: st });
        return;
      }
    }
  }
  jobOutcome.add(1, { path: 'new', outcome: 'poll_timeout' });
}

export function aiOld() {
  if (stopped()) return;
  const users = data.old;
  const u = users[exec.scenario.iterationInTest % users.length];
  const r = http.post(API, JSON.stringify(survey()), { headers: headers(u), tags: { op: 'legacy_post' }, timeout: '90s' });
  jobOutcome.add(1, { path: 'old', outcome: `http_${r.status}` });
}

export function handleSummary(d) {
  return { '/out/k6-summary.json': JSON.stringify(d) };
}
