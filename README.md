# 꾸기(Kkugi)

> 사용자가 기록하는 앱이 아니라, **꾸기가 미리 준비해 두고 사용자는 확인만 하는** AI 건강 코치.
> Android 폰이 주 무대이고, 웹은 랜딩 페이지와 관리자다. 워치 앱은 폐기하고 폰 홈 화면 위젯으로 바꿨다(ADR-0031).
> 냠냠코치(NyamNyam) v1을 리뉴얼한 프로젝트다. 기획서와 코드 패키지(`com.nyamnyam`)에는 이전 이름이 남아 있다. Android 앱 ID(`applicationId`)는 `com.kkugi`다.

- 기획서: [docs/renewal/plan.md](docs/renewal/plan.md) — 기능·여정·아키텍처(5장)·팀과 일정(6장)
- 결정 기록: [docs/adr/](docs/adr/README.md) — 결정 1건당 문서 1개. 목록과 상태는 그 README의 표
- 협업 문서: [docs/README.md](docs/README.md) — 문서 역할, Secret 관리, AI 작업 규칙([AGENTS.md](AGENTS.md)). Git·Jira 컨벤션은 [convention/](convention/README.md)

## 저장소 구조

최상위는 배포·기술 경계, 내부는 도메인 경계다(plan.md 5.4).

| 디렉터리 | 표면 | 내용 | 안내 |
|---|---|---|---|
| `android/` | Android 폰 | `:app` `:core` `:designsystem` `:feature:{member,meal,workout,coaching,growth,home}` (ADR-01·05·18·28·31). 워치 모듈은 제거했다 | [android/README.md](android/README.md) |
| `backend/` | Spring Boot | `domain/{…}/{presentation,application,model,infrastructure}` · `global/` · 공통 `infrastructure/` (ADR-0021·0008) | [backend/README.md](backend/README.md) |
| `web/` | React + Vite | 랜딩 페이지·관리자, `generated/` API 타입 (ADR-10) | [web/README.md](web/README.md) |
| `ai/` | FastAPI | 추론 전용(Vision · Claude 코칭), Spring만 호출 (ADR-11) | [ai/README.md](ai/README.md) |
| `ml/` | 학습·평가 | datasets · training · evaluation · registry, MLflow (ADR-11) | [ml/README.md](ml/README.md) |
| `contracts/` | API 계약 | `openapi.json` · `ai-openapi.json` — 빌드 산출물, 손 편집 금지 (ADR-09) | — |
| `infra/` | 실행 환경 | docker compose · nginx · (CI) | [infra/README.md](infra/README.md) |
| `docs/` | 문서 | 기획서 · ADR · 협업 규칙 | [docs/README.md](docs/README.md) |
| `convention/` | 협업 컨벤션 | Git 컨벤션 · Jira 컨벤션 | [convention/README.md](convention/README.md) |
| `scripts/` | 저장소 공통 도구 | `jira/` Jira 업무 생성, `agent_records/` 작업별 세션 연결·MR 기록 hook | [Jira](scripts/jira/README.md) · [에이전트 기록](scripts/agent_records/README.md) |

## 검증 명령

저장소 루트에서 실행한다. 영역 명령은 [harness.json](harness.json)의 `verify`가 기준이다.

| 영역 | 명령 |
|---|---|
| backend | `cd backend && ./gradlew build` (종료 검증 hook은 명령마다 600초까지 기다린다, `harness.json`의 `hooks.stop_timeout_sec`) |
| web | `npm --prefix web run check:api` · `npm --prefix web run lint` · `npm --prefix web run format:check` · `npm --prefix web run test:run` · `npm --prefix web run build` |
| android | `android/gradlew -p android ktlintCheck :konsist-test:test` (종료 검증 hook도 이 명령만 돈다) |
| android CI 전용 | 매일 밤 `main`에서 도는 전체 검사다. `android/gradlew -p android :app:check :core:check :designsystem:check` · `android/gradlew -p android :feature:member:check :feature:meal:check :feature:workout:check :feature:coaching:check :feature:growth:check :feature:home:check` · `android/gradlew -p android :konsist-test:test`. MR은 `verify-android`가 ktlint·Konsist·debug 단위 테스트·debug lint를 돈다 |
| ai | `python -m pytest ai/tests -q` (harness.json 영역 아님, [ai/README.md](ai/README.md)) |
| ml | `python -m pytest ml -q` (harness.json 영역 아님. torch·Node가 없으면 그 테스트는 건너뛴다, [infra/README.md](infra/README.md) CI 절) |
| infra | `docker compose -f infra/docker-compose.yml --env-file infra/.env config --quiet` |
| scripts/jira | `python -m pytest scripts/jira/tests -q` |
| scripts/food_catalog | `python -m unittest scripts.food_catalog.test_preprocess -v` ([전처리·적재 절차](scripts/food_catalog/README.md)) |
| scripts/agent_records | `python -m pytest scripts/agent_records/tests -q` |
| scripts/contracts | `python -m pytest scripts/contracts/tests -q` |

로컬 통합 실행(MySQL·Redis·MLflow·backend·ai·nginx)은 [infra/README.md](infra/README.md)를 본다.
Secret은 커밋하지 않고 각 디렉터리의 `.env.example`에 이름만 둔다([Secret 관리 규칙](docs/secret-environment-variables.md)).
