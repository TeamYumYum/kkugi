import http from 'k6/http';
import { Trend, Counter } from 'k6/metrics';
const N = +(__ENV.N || 1000), VUS = +(__ENV.VUS || 10), B = 'http://127.0.0.1:8080';
const LIMIT = __ENV.LIMIT || '300s';
const H = { 'Content-Type': 'application/json' };
export const onboard = new Trend('onboard_ms', true), probe = new Trend('probe_ms', true);
const ok = new Counter('onboard_ok'), bad = new Counter('onboard_fail'), pok = new Counter('probe_ok'), pbad = new Counter('probe_fail');
export const options = {
  setupTimeout: '180s', summaryTrendStats: ['count', 'p(50)', 'p(95)', 'p(99)', 'max'],
  scenarios: {
    onboarding: { executor: 'shared-iterations', vus: VUS, iterations: N, maxDuration: LIMIT, gracefulStop: '1s', exec: 'onboarding' },
    // 온보딩과 무관한 회원의 조회. 연결 풀을 함께 쓰는 다른 API가 받는 영향을 본다
    probe: { executor: 'constant-arrival-rate', rate: 5, timeUnit: '1s', duration: __ENV.PROBE || '20s', preAllocatedVUs: 50, maxVUs: 300, gracefulStop: '1s', exec: 'probing' },
  },
};
const body = JSON.stringify({ nickname: '꾸기친구', healthGoal: 'MAINTAIN', gender: 'MALE', birthDate: '1998-03-02', heightCm: 175, weightKg: 70, activityLevel: 'LIGHT' });
const auth = (t) => ({ headers: { ...H, Authorization: `Bearer ${t}` }, timeout: '120s' });
export function setup() {
  const tokens = [];
  for (let i = 0; i <= N; i += 20) {
    const reqs = [];
    for (let j = i; j < Math.min(i + 20, N + 1); j++) reqs.push(['POST', `${B}/api/v1/auth/login/dev`, JSON.stringify({ email: `u${j}@example.com` }), { headers: H }]);
    for (const r of http.batch(reqs)) tokens.push(r.json('data.accessToken') || r.json('data.tokens.accessToken'));
  }
  if (tokens.some((t) => !t)) throw new Error('로그인 실패');
  http.post(`${B}/api/v1/members/me/onboarding`, body, auth(tokens[N]));
  sleep(12); // 서버와 소비자가 준비된 상태에서 시작한다
  return { tokens };
}
import exec from 'k6/execution';
import { sleep } from 'k6';
export function onboarding(d) {
  const r = http.post(`${B}/api/v1/members/me/onboarding`, body, auth(d.tokens[exec.scenario.iterationInTest]));
  onboard.add(r.timings.duration); (r.status === 200 ? ok : bad).add(1);
}
export function probing(d) {
  const r = http.get(`${B}/api/v1/members/me/profile`, auth(d.tokens[N]));
  probe.add(r.timings.duration); (r.status === 200 ? pok : pbad).add(1);
}
export function handleSummary(s) { return { '/out/k6.json': JSON.stringify(s.metrics) }; }
