// S15P31E101-805 피크 증설 비교 부하. 도착률을 단계별로 고정하는 열린 모델이다.
// 요청 구성은 2026-11-23 합성 부하의 비율을 따른다(음식 검색 33%, 성장 조회 18%, 식사 저장 17%, 토큰 갱신 16%, 하루 식사 조회 16%).
import http from 'k6/http';
import exec from 'k6/execution';
import { check } from 'k6';

const BASE = __ENV.BASE || 'http://ps-nginx';
const USERS = Number(__ENV.USERS || 200);
const STEPS = (__ENV.STEPS || '20,40,60,80,100,130,160').split(',').map(Number);
const STEP_SEC = Number(__ENV.STEP_SEC || 45);
const WARM_SEC = Number(__ENV.WARM_SEC || 60);
const KEYWORDS = ['김치', '밥', '닭', '라면', '우유', '사과', '계란', '돼지', '국', '빵'];

const scenarios = {
  warmup: { executor: 'constant-arrival-rate', rate: 20, timeUnit: '1s', duration: `${WARM_SEC}s`,
    preAllocatedVUs: 50, maxVUs: 400, gracefulStop: '0s' },
};
const thresholds = {};
STEPS.forEach((rate, i) => {
  const name = `r${rate}`;
  scenarios[name] = { executor: 'constant-arrival-rate', rate, timeUnit: '1s', duration: `${STEP_SEC}s`,
    startTime: `${WARM_SEC + i * STEP_SEC}s`, preAllocatedVUs: Math.min(rate, 400), maxVUs: 1500, gracefulStop: '5s' };
  // 단계별 하위 지표를 요약에 남기려고 항상 통과하는 기준을 건다
  thresholds[`http_req_duration{scenario:${name}}`] = ['max>=0'];
  thresholds[`http_req_failed{scenario:${name}}`] = ['rate>=0'];
  thresholds[`dropped_iterations{scenario:${name}}`] = ['count>=0'];
  thresholds[`iterations{scenario:${name}}`] = ['count>=0'];
  for (const op of ['foods', 'growth', 'meal_post', 'refresh', 'meals_get']) {
    thresholds[`http_req_duration{scenario:${name},op:${op}}`] = ['max>=0'];
  }
});

export const options = {
  scenarios, thresholds,
  summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)', 'max', 'count'],
  setupTimeout: '600s',
  discardResponseBodies: false,
};

function post(path, body, token, op) {
  const headers = { 'Content-Type': 'application/json' };
  if (token) headers.Authorization = `Bearer ${token}`;
  return http.post(`${BASE}/api/v1${path}`, JSON.stringify(body), { headers, tags: { op } });
}

export function setup() {
  const users = [];
  for (let i = 0; i < USERS; i++) {
    const email = `ps-${i}-${Date.now()}@synthetic.kkugi.test`;
    const r = post('/auth/login/dev', { email }, null, 'setup');
    if (r.status !== 200) throw new Error(`dev login ${r.status} ${r.body}`);
    const d = r.json().data;
    const o = post('/members/me/onboarding', { nickname: `ps${i}`, healthGoal: 'LOSE', gender: 'MALE',
      birthDate: '1997-01-01', heightCm: 173, weightKg: 76, activityLevel: 'LIGHT' }, d.accessToken, 'setup');
    if (o.status >= 300) throw new Error(`onboarding ${o.status} ${o.body}`);
    users.push({ access: d.accessToken, refresh: d.refreshToken });
  }
  const f = http.get(`${BASE}/api/v1/foods?keyword=${encodeURIComponent('밥')}&size=20`,
    { headers: { Authorization: `Bearer ${users[0].access}` } });
  const foods = f.json().data.content || f.json().data.items || f.json().data;
  const foodIds = foods.map((x) => x.id || x.foodId).filter(Boolean);
  if (!foodIds.length) throw new Error(`no foods ${f.body.slice(0, 300)}`);
  console.log(`SETUP_END ${Date.now()}`);
  return { users, foodIds };
}

// 조회와 저장은 미리 만든 회원의 액세스 토큰을 나눠 쓴다(무상태라 공유해도 된다).
// 리프레시 토큰은 회전하므로 VU마다 처음 갱신할 때 자기 회원으로 로그인하고, 회전된 값을 VU 안에 보관한다
let mine = null;
let own = null;

function uuid() {
  const h = '0123456789abcdef';
  let s = '';
  for (let i = 0; i < 32; i++) s += h[Math.floor(Math.random() * 16)];
  return `${s.slice(0, 8)}-${s.slice(8, 12)}-4${s.slice(13, 16)}-a${s.slice(17, 20)}-${s.slice(20)}`;
}

export default function (data) {
  if (!mine) mine = Object.assign({}, data.users[(exec.vu.idInTest - 1) % data.users.length]);
  const auth = { headers: { Authorization: `Bearer ${mine.access}` } };
  const p = Math.random();
  let r;
  if (p < 0.33) {
    const kw = KEYWORDS[Math.floor(Math.random() * KEYWORDS.length)];
    r = http.get(`${BASE}/api/v1/foods?keyword=${encodeURIComponent(kw)}&size=20`, Object.assign({ tags: { op: 'foods' } }, auth));
  } else if (p < 0.51) {
    r = http.get(`${BASE}/api/v1/growth/me`, Object.assign({ tags: { op: 'growth' } }, auth));
  } else if (p < 0.68) {
    const food = data.foodIds[Math.floor(Math.random() * data.foodIds.length)];
    r = post('/meals', { clientUuid: uuid(), clientRevision: 1, eatenAt: new Date().toISOString().replace('Z', '+00:00'),
      mealType: 'LUNCH', items: [{ foodId: food, grams: 200 }] }, mine.access, 'meal_post');
  } else if (p < 0.84) {
    if (!own) {
      const l = post('/auth/login/dev', { email: `ps-r-${exec.vu.idInTest}-${Date.now()}@synthetic.kkugi.test` }, null, 'login');
      if (l.status !== 200) { check(l, { ok: () => false }); return; }
      own = l.json().data.refreshToken;
    }
    r = post('/auth/refresh', { refreshToken: own }, null, 'refresh');
    if (r.status === 200) own = r.json().data.refreshToken;
  } else {
    const today = new Date(Date.now() + 9 * 3600 * 1000).toISOString().slice(0, 10);
    r = http.get(`${BASE}/api/v1/meals?date=${today}`, Object.assign({ tags: { op: 'meals_get' } }, auth));
  }
  check(r, { ok: (x) => x.status >= 200 && x.status < 300 });
}

export function handleSummary(data) {
  // setup이 발급한 측정용 토큰은 남기지 않는다
  const { setup_data, ...rest } = data;
  return { '/out/summary.json': JSON.stringify(rest) };
}
