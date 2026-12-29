# web

꾸기(Kkugi) 웹은 랜딩 페이지, 관리자 화면, 이용권 결제 화면을 제공한다. React 19 + Vite + react-router를 사용한다(ADR-0010).
회원용 웹 대시보드는 폐기했다(2026-11-02, S15P31E101-444). 회원 화면은 이용권 결제만 있다(ADR-0038). 현행 범위는 [MVP2 기능 목록](../docs/requirements/mvp/MVP2/README.md)을 따른다.
관리자 웹은 별도 트랙으로 개발한다. 담당자는 [역할 분배](../docs/roles.md)를 따른다.

## 실행

Node 22. `web/`에서:

```bash
npm ci
cp .env.example .env    # VITE_API_BASE_URL 값을 채운다(비우면 같은 출처)
npm run dev
```

## 검증

저장소 루트에서 실행한다(`harness.json` 영역 검증 명령과 같다).

```bash
npm --prefix web ci
npm --prefix web run lint
npm --prefix web run format:check
npm --prefix web run test:run
npm --prefix web run build
```

## 구조

```
src/
├── api/          공통 클라이언트(client.ts의 request<T>())와 도메인별 함수(meals.ts …)
├── generated/    openapi-typescript 출력(ADR-09) — 손으로 수정 금지, generated/README.md
├── components/   공용 UI(평평하게)
├── pages/        화면. 영역별 폴더 dashboard/ meals/ workouts/ reports/ admin/
├── hooks/ contexts/ layouts/ routes/ mocks/ types/ utils/
└── main.tsx
```

- 현재 코드의 라우트: `/` 랜딩, `/dashboard` 기존 대시보드 셸, `/login` 로그인, `/admin` 검수 목록과 `/admin/correction-pairs/:id` 검수 상세(역할 가드 `routes/RequireRole` + AdminLayout), `/passes` 이용권 구매와 `/passes/result` 결제 결과(회원 가드, ADR-0038)
- `dashboard/` 등 회원용 화면의 기존 코드는 남아 있다. 이 폴더 구조와 `/dashboard` 라우트는 현행 제품 범위를 뜻하지 않는다.
- 관리자 화면 상한은 ADR-0010의 3개를 유지한다. 같은 ADR의 회원 대시보드 6개 상한은 대시보드 폐기로 적용하지 않는다.
- 로그인은 개발용 이메일 로그인이다. 서버에 `AUTH_DEV_LOGIN_ENABLED`가 켜져 있어야 한다. 토큰과 역할은 `api/session.ts`가 `sessionStorage`에 둔다. `api/client.ts`가 Bearer 헤더와 401 재발급을 맡는다([인증 설계](../docs/design/auth.md) 2·3·5.3절)
- 역할 가드는 로그인 전이면 `/login?next=<원래 경로>`로 보낸다. 역할이 맞지 않으면 거부 화면을 보여 준다. 관리자 계정은 DB에서 `member.role`을 `ADMIN`으로 바꿔 지정한다(인증 설계 5.5절)
- 계층 경계·접근성 규칙은 키트가 생성한 `eslint.harness.js`가 검사한다(손으로 고치지 않는다, `web/AGENTS.md`)

## 스캐폴드

저장소 루트에서:

```bash
python <ai-dev-harness>/bin/harness.py scaffold web screen MealList --var area=meals --target .
python <ai-dev-harness>/bin/harness.py scaffold web api meals --target .
```

`screen`이 출력하는 조각을 `routes/paths.ts`·`routes/router.tsx`에 붙인다.

## API 타입 생성

```bash
npm run gen:api   # ../contracts/openapi.json → src/generated/api.ts
```

계약이 바뀌면 다시 생성한다. 계약은 저장소 루트의 `python scripts/contracts/generate_openapi.py`로 만든다(`contracts/README.md`).

## 환경 변수

| 이름 | 쓰임 |
| --- | --- |
| `VITE_API_BASE_URL` | API 서버 출처. 비우면 같은 출처의 `/api/v1`로 요청한다 |
| `DEV_PROXY_TARGET` | 개발 서버가 `/api`를 넘길 backend 주소. 비우면 `http://localhost:8080`이다. 빌드 결과에는 들어가지 않는다 |

공용 앱 서버(`https://kkugi.duckdns.org`)에 올리는 빌드는 nginx가 웹과 `/api/`를 같은 출처로 내보내므로 값을 비운다.
backend에 CORS 설정이 없어서, 로컬 dev 서버(`localhost:5173`)에서 이 값을 공용 서버로 두면 브라우저가 요청을 막는다.
로컬에서 로그인하려면 다음처럼 설정한다. 그러면 개발 서버가 `/api`를 같은 출처로 넘긴다.

1. `VITE_API_BASE_URL`을 비운다.
2. backend를 `AUTH_DEV_LOGIN_ENABLED=true`로 띄운다.
3. `DEV_PROXY_TARGET`이 그 backend를 가리키게 한다.

`VITE_` 변수는 빌드 결과에 그대로 들어가므로 Secret을 넣지 않는다. `.env`는 커밋하지 않는다.
