# 꾸기(Kkugi)

<p align="center">
  <img src="docs/assets/kkugi-character/poses/wave.png" alt="손을 흔드는 꾸기 캐릭터" width="160" />
</p>

<p align="center">
  <b>사진 한 장이면 꾸기가 기록해 두는 AI 건강 코치</b><br />
  사용자가 기록하는 앱이 아니라, 꾸기가 미리 준비해 두고 사용자는 확인만 하는 앱이다.
</p>

<p align="center">
  <a href="https://kkugi.duckdns.org/">서비스 소개 페이지</a> ·
  <a href="https://teamyumyum.github.io/">기술 블로그</a> ·
  <a href="docs/renewal/plan.md">기획서</a> ·
  <a href="docs/adr/README.md">결정 기록(ADR)</a>
</p>

꾸기는 '꾸준히 기록하다'의 줄임말이다. 동시에 때맞춰 알려 주는 뻐꾸기의 '꾸기'이기도 하다.
식단·운동 기록 앱은 입력이 번거로워 사흘을 넘기기 어렵다. 그래서 꾸기는 입력을 줄이는 데 AI를 쓴다.
사진이 입력 폼을 대신하고, 목표 칼로리와 마지막 끼니는 꾸기가 먼저 계산해 제시한다. 사용자는 확인하거나 조금 고친다.

Android 폰 앱이 주 무대다. 웹은 소개 페이지와 관리자 화면이다. 워치 앱은 폐기하고 폰 홈 화면 위젯으로 바꿨다([ADR-0031](docs/adr/0031-drop-watch-app-for-widget.md)).
이 프로젝트는 냠냠코치(NyamNyam) v1을 6인 팀이 8주 동안 리뉴얼한 결과다. 그래서 코드 패키지(`com.nyamnyam`)에는 이전 이름이 남아 있다. Android 앱 ID는 `com.kkugi`다.

## 목차

1. [화면](#화면)
2. [주요 기능](#주요-기능)
3. [AI와 MLOps](#ai와-mlops)
4. [아키텍처](#아키텍처)
5. [기술 스택](#기술-스택)
6. [개발 지원 도구와 관련 링크](#개발-지원-도구와-관련-링크)
7. [팀](#팀)
8. [저장소 구조](#저장소-구조)
9. [로컬 실행과 검증](#로컬-실행과-검증)

## 화면

아래 화면은 모두 배포 서버(`https://kkugi.duckdns.org`)에서 2026-11-18에 캡처했다. 앱 화면은 배포 서버에 붙은 Android 앱을 심사용 계정으로 열어 찍었다.

### 웹 소개 페이지

뻐꾸기 시계 창이 열리며 꾸기가 인사하고, 스크롤을 따라 식사·운동 기록 장면이 이어진다.

| 첫 화면 | 기록 장면 | 시작하기 |
| :---: | :---: | :---: |
| <img src="docs/assets/readme/web-landing-hero.webp" alt="뻐꾸기 시계 창에서 꾸기가 나오는 첫 화면" width="300" /> | <img src="docs/assets/readme/web-landing-record.webp" alt="식사와 운동 사진이 모여 꾸준히 기록 문구를 만드는 장면" width="300" /> | <img src="docs/assets/readme/web-landing-start.webp" alt="오늘부터 꾸준히 문구와 시작 버튼" width="300" /> |

### Android 앱

| 시작 | 홈 | 식사 | 식사 추가 |
| :---: | :---: | :---: | :---: |
| <img src="docs/assets/readme/app-login.webp" alt="카카오와 Google 로그인 버튼이 있는 시작 화면" width="190" /> | <img src="docs/assets/readme/app-home.webp" alt="숲에 서 있는 꾸기와 스트릭이 보이는 홈" width="190" /> | <img src="docs/assets/readme/app-meal.webp" alt="남은 칼로리와 영양소 비율이 보이는 식사 탭" width="190" /> | <img src="docs/assets/readme/app-meal-add.webp" alt="사진 찍기, 앨범, 음식 이름 검색 메뉴" width="190" /> |
| 소셜 로그인으로 바로 시작한다 | 꾸기와 스트릭을 한눈에 본다 | 남은 칼로리와 탄단지를 본다 | 사진·앨범·검색으로 기록한다 |

| 운동 | 꾸기에게 묻기 | 목표 칼로리 | 성장 길 |
| :---: | :---: | :---: | :---: |
| <img src="docs/assets/readme/app-workout.webp" alt="주간 운동 횟수 선택과 루틴 추천 카드가 있는 운동 탭" width="190" /> | <img src="docs/assets/readme/app-chat-answer.webp" alt="운동 뒤 식사를 묻는 질문에 꾸기가 답한 채팅" width="190" /> | <img src="docs/assets/readme/app-goal.webp" alt="자동으로 정한 하루 목표 칼로리와 근거" width="190" /> | <img src="docs/assets/readme/app-growth.webp" alt="요일별 발판을 걷는 꾸기와 오늘 판정 카드" width="190" /> |
| 꾸기가 루틴을 짜 준다 | 영양 질문에 답을 받는다 | 목표와 그 근거를 본다 | 매일의 판정과 뱃지를 본다 |

| 스트릭 달력 | 배지 모음 | 마이 |
| :---: | :---: | :---: |
| <img src="docs/assets/readme/app-streak.webp" alt="식단과 운동 스트릭을 표시한 달력" width="190" /> | <img src="docs/assets/readme/app-badges.webp" alt="첫 기록, 스트릭, 운동 볼륨 배지 목록" width="190" /> | <img src="docs/assets/readme/app-profile.webp" alt="하루 목표, 체중, 목표와 신체 정보가 있는 마이 화면" width="190" /> |
| 식단·운동 연속 기록을 본다 | 마일스톤 배지를 모은다 | 목표와 신체 정보를 고친다 |

## 주요 기능

기능은 도메인(Bounded Context) 여섯 개로 나뉜다. 각 도메인은 한 명의 컨텍스트 관리자가 폰 화면부터 서버와 DB까지 맡는다([역할 분배](docs/roles.md)).

| 도메인 | 회원이 할 수 있는 것 |
| --- | --- |
| **Member** | 카카오·Google로 로그인한다. 온보딩에서 건강 목표와 신체 정보를 입력하면 코칭 계획이 만들어진다. 프로필을 고치거나 탈퇴한다 |
| **Meal** | 음식 사진을 찍으면 Vision 모델이 음식 후보를 제시한다. 회원은 결과를 확인하거나 고쳐서 저장한다. 사진이 어려우면 음식 이름으로 찾는다 |
| **Workout** | 꾸기가 목표와 신체 정보로 루틴을 추천한다. 설문으로 AI 추천도 받는다. 세트와 휴식 타이머로 운동을 기록하고, 완료 화면에서 볼륨과 새 PR을 본다 |
| **Coaching** | 목표 칼로리와 영양 비율을 받는다. 목표는 식사·체중 기록에 맞춰 매주 다시 조정된다. 저녁에는 마지막 끼니를 추천받고, 지난주 리포트를 본다. 영양 질문은 채팅으로 묻는다 |
| **Growth** | 식단·운동 스트릭을 쌓는다. 첫 기록, 스트릭 마일스톤, PR에 이르면 뱃지를 받는다 |
| **Admin / ML** | 관리자는 웹에서 회원이 고친 인식 결과를 검수한다. 승인된 수정은 다음 모델의 학습 데이터가 된다 |

이 밖에 다음 기능이 있다.

- **홈 화면 위젯**: 앱을 열지 않고 오늘의 기록 상태를 본다.
- **푸시 알림(FCM)**: 23시까지 식사 기록이 없을 때, 스트릭이 끊길 것 같을 때, 마지막 끼니 추천과 주간 리포트가 나왔을 때 알린다.
- **웹 소개 페이지**: 방문자에게 꾸기를 소개한다. 회원용 웹 대시보드는 폐기했다.

기능의 상세 요구사항은 [요구사항 명세](docs/requirements/README.md)와 [MVP2 기능 목록](docs/requirements/mvp/MVP2/README.md)에 있다.

## AI와 MLOps

꾸기의 AI는 채팅보다 입력 화면을 없애는 데 쓴다. 사진이 입력 폼을 대신하고, 회원의 수정 한 번이 다음 모델의 학습 데이터가 된다.

```mermaid
flowchart LR
    A[회원이 사진 촬영] --> B[Vision 추론<br/>탐지 + 분류]
    B --> C[회원이 확인·수정]
    C --> D[(예측값과 수정값 보존)]
    D --> E[관리자 웹 검수]
    E --> F[데이터셋 버전]
    F --> G[학습·오프라인 평가<br/>품질 게이트]
    G --> H[MLflow 레지스트리<br/>Staging → Production]
    H --> B
```

| 구성 | 내용 | 문서 |
| --- | --- | --- |
| 음식 인식 | OWL-ViT 탐지기가 음식 상자를 찾고, ConvNeXt-B 분류기(1,020개 음식, INT8)가 상자마다 분류한다. 두 모델 모두 ONNX로 서빙한다 | [ml/README.md](ml/README.md) |
| 독립 평가 | 학습에 쓰지 않은 실제 식단 사진을 봉인해 두고, 동결한 모델을 한 번만 평가한다 | [D6 봉인 평가](docs/ml/vision-d6-sealed-evaluation.md) |
| 영양 채팅 | E5 임베딩으로 질문에 필요한 기록과 기간을 고른다. Spring이 그 집계값을 넘기면, 관련 영양 문서와 함께 답을 만든다(RAG) | [내부 채팅 계약](docs/api/ai-chat.md) · [RAG 실험 요약](docs/ml/rag-experiment-summary-2026-11-06.md) |
| 코멘트 생성 | 주간 리포트 코멘트와 루틴 추천은 LLM이 만든다. 모든 LLM 호출은 한 진입점(`claude_service`)을 거친다 | [ai/README.md](ai/README.md) |
| 모델 운영 | 실험·모델 버전·승격을 MLflow에 남긴다. 추론 서버는 Production 버전을 불러오고, 없으면 로컬 캐시를 쓴다 | [ADR-0011](docs/adr/0011-mlflow-and-ai-ml-split.md) |

## 아키텍처

폰과 웹은 Spring만 호출한다. FastAPI 추론 서버와 MLflow는 밖에 열지 않고, Spring의 `infrastructure/ai`만 FastAPI를 부른다([ADR-0011](docs/adr/0011-mlflow-and-ai-ml-split.md)).

```mermaid
flowchart LR
    subgraph Client[클라이언트]
        P[Android 앱<br/>+ 홈 화면 위젯]
        W[React 웹<br/>소개·관리자]
    end
    subgraph App[앱 서버]
        N[nginx]
        S[Spring Boot]
        F[FastAPI 추론]
    end
    subgraph Data[데이터 서버]
        DB[(MySQL)]
        R[(Redis)]
        M[MLflow]
    end
    subgraph Obs[관측 서버]
        G[Prometheus · Loki<br/>Tempo · Grafana]
        AO[AgentOps 수신]
    end
    P --> N
    W --> N
    N --> S
    S --> F
    S -. SSH 터널 .-> DB
    S -. SSH 터널 .-> R
    F -. SSH 터널 .-> M
    S -- Alloy --> G
    S --> FCM[FCM 푸시]
    S --> S3[S3 식사 사진]
```

- **서버 배치**: 앱 서버, 데이터 서버, 관측 서버 세 대로 나눈다. 데이터 서버는 인터넷에 열지 않고 SSH 터널로만 붙는다([ADR-0027](docs/adr/0027-server-layout.md)).
- **도메인 경계**: backend 도메인 사이의 상태 변경은 도메인 이벤트로 전파하고, 조회만 다른 도메인의 public service를 부른다([ADR-0008](docs/adr/0008-domain-events.md)).
- **API 계약**: OpenAPI 계약(`contracts/`)에서 웹 타입과 Android DTO를 생성한다. 손으로 DTO를 만들지 않는다([ADR-0009](docs/adr/0009-openapi-contract-generation.md)).
- **배포**: `main`에 병합하면 GitLab CI가 검증하고, 앱 서버의 배포 전용 Runner가 두 자리(blue-green) 중 하나로 backend를 교체한다([배포 Runbook](docs/operations/runbooks/deploy.md)).

## 기술 스택

| 영역 | 기술 |
| --- | --- |
| Android | Kotlin 2.2, Jetpack Compose, Hilt, Retrofit, Room, Glance 위젯, FCM |
| Backend | Java 25, Spring Boot 4.0, Spring Security(OAuth2 Resource Server), JPA, Flyway, Redis |
| Web | React 19, TypeScript 6, Vite 8, React Router |
| AI 추론 | Python 3.12, FastAPI, ONNX Runtime, Claude·OpenAI·xAI Grok(공급자 설정으로 선택), LangChain Core(채팅 v2 LCEL, 플래그) |
| ML | PyTorch, timm, MLflow 3, AI Hub 음식 이미지 데이터 |
| 인프라 | Docker Compose, nginx, AWS Lightsail·EC2, S3, GitLab CI |
| 관측 | Grafana Alloy, Prometheus, Loki, Tempo, Grafana |
| 협업 | GitLab MR, Jira, Claude Code·Codex, ai-dev-harness |

## 개발 지원 도구와 관련 링크

팀은 AI 코딩 도구로 개발하면서 규칙, 검증, 기록, 관측을 도구로 묶었다. 아래 표는 각 도구의 위치와 설명이다.

| 도구 | 하는 일 | 링크 |
| --- | --- | --- |
| **기술 블로그** | 팀이 꾸기를 만들며 고민한 설계와 트러블슈팅을 글로 남긴다 | [teamyumyum.github.io](https://teamyumyum.github.io/) |
| **하네스(ai-dev-harness)** | AI 작업의 판정(경량·표준·엄격), 플랜·리뷰 산출물, 로컬 hooks, 아키텍처 규칙 테스트, MR 본문 검사를 한 설정으로 묶는다 | [harness.json](harness.json) · [.harness/](.harness/) · [AGENTS.md](AGENTS.md) |
| **AgentOps** | 팀원 PC의 Claude Code·Codex 텔레메트리(토큰, 추정 비용, 도구 허용·거부, hooks 개입)를 관측 서버로 모아 Grafana에서 사람별로 본다 | [ADR-0026](docs/adr/0026-agent-telemetry-ingest.md) · [AgentOps Runbook](docs/operations/runbooks/agentops.md) · [실행 근거 Runbook](docs/operations/runbooks/agentops-evidence.md) |
| **에이전트 기록** | 작업별 에이전트 세션을 Jira 키에 연결하고, MR 본문에 세션·토큰·비용 기록을 채운다 | [scripts/agent_records/](scripts/agent_records/README.md) |
| **AI 결과 검증** | 바뀐 backend 줄에 결함을 넣어 테스트가 잡는지 보고, PR 본문의 주장을 저장소와 대조한다 | [scripts/ai_verify/](scripts/ai_verify/README.md) · [반복된 결함](scripts/ai_verify/lessons.md) |
| **동시성 버그 재현 검사** | Claude가 겹칠 수 있는 자리를 찾아 MySQL 테스트를 쓰고, 겹칠 때만 실패하는지로 버그인지 판정한다 | [scripts/race_check/](scripts/race_check/README.md) |
| **MLflow** | Vision 모델의 실험, 지표, 모델 버전, Staging·Production 승격을 기록한다. UI는 데이터 서버 SSH 터널로 연다 | [ml/registry/](ml/registry/README.md) · [infra/README.md](infra/README.md) |
| **Locust 부하 테스트** | 주간 목표 재조정 배치 중 회원 요청의 응답 시간을 쟀다. 쓰기 때만 잠그는 구조로 바꿔 배치 중 p95를 2,609ms에서 14ms로 낮췄다 | [scripts/load/weekly-adjust/](scripts/load/weekly-adjust/README.md) · [측정 결과](docs/design/weekly-target-adjustment.md) |
| **관측 스택** | backend 지표·로그·추적을 Alloy로 모아 Prometheus·Loki·Tempo에 저장하고 Grafana 대시보드로 본다. Grafana는 SSH 터널로 연다 | [infra/README.md 관측 스택](infra/README.md) · [ADR-0020](docs/adr/0020-observability-and-traffic-server.md) |
| **인공 트래픽** | 실제 사용 패턴을 흉내 낸 가상 사용자로 운영 관측 데이터를 만드는 계획이다. 운영 기준은 초안이고, 발생기는 아직 구현하지 않았다 | [인공 트래픽 운영 기준](docs/operations/synthetic-traffic.md) |
| **Jira 자동화** | 업무 항목의 중복을 확인하고 계획 파일로 일괄 생성한다 | [scripts/jira/](scripts/jira/README.md) · [Jira 컨벤션](convention/jira-convention.md) |
| **GitHub Actions** | PR마다 backend 기본 빌드, 계약 검사, MySQL·Kafka·Redis 테스트를 돌린다 | [backend.yml](.github/workflows/backend.yml) · [infra/README.md CI 절](infra/README.md) |
| **GitLab CI** | 바뀐 영역의 검증만 MR마다 돌리고, Android 전체 검사는 매일 밤 돌린다. 병합 뒤 배포까지 이어진다 | [.gitlab-ci.yml](.gitlab-ci.yml) · [infra/README.md CI 절](infra/README.md) |

기술 블로그의 주요 글은 다음과 같다.

- [재시도 횟수는 같은데 성공률은 36%에서 85%로: 재시도 정책을 실험으로 정하기](https://teamyumyum.github.io/posts/retry-policy-experiment)
- [DDD를 어떻게 적용해야 할까? 꾸기를 설계하며 고민한 것들](https://teamyumyum.github.io/posts/ddd-domain-boundaries)
- [회원 탈퇴 과정에서 발생한 check-then-act(TOCTOU) 문제 해결하기](https://teamyumyum.github.io/posts/check-then-act)
- [ASD-STE100을 한국어 문서에 적용하기](https://teamyumyum.github.io/posts/ste-writing-rules)
- [영양표 질문에 답하는 RAG 설계기 ① 검색 모델은 어떻게 골랐나](https://teamyumyum.github.io/posts/rag-retrieval-model-selection)
- [영양표 질문에 답하는 RAG 설계기 ② 생성 모델에 무엇을 맡길까](https://teamyumyum.github.io/posts/rag-generation-model-design)

## 팀

팀 이름은 TeamYumYum이다. 6명이 도메인을 하나씩 맡아 폰부터 서버까지 개발하고, 공통 경로와 트랙을 나눠 맡았다.

| 이름 | 컨텍스트 관리자 | 공통 경로·트랙 |
| --- | --- | --- |
| 설문혁 | Member, Admin | |
| 김균호 | Meal | 백엔드 공통 |
| 정상훈 | Workout | Android 공통 |
| 신재은 | Coaching | 인프라 |
| 홍백남준 | Growth | |
| 박시현 | | Web 트랙, AI·ML 트랙, 저장소 규칙 |

역할의 정의와 리뷰 규칙은 [역할 분배](docs/roles.md)에 있다.

## 저장소 구조

최상위는 배포·기술 경계로 나누고, 내부는 도메인 경계로 나눈다(기획서 5.4).

| 디렉터리 | 표면 | 내용 | 안내 |
|---|---|---|---|
| `android/` | Android 폰 | `:app` `:core` `:designsystem` `:feature:{member,meal,workout,coaching,growth,home}` (ADR-01·05·18·28·31). 워치 모듈은 제거했다 | [android/README.md](android/README.md) |
| `backend/` | Spring Boot | `domain/{…}/{presentation,application,model,infrastructure}` · `global/` · 공통 `infrastructure/` (ADR-0021·0008) | [backend/README.md](backend/README.md) |
| `web/` | React + Vite | 소개 페이지·관리자, `generated/` API 타입 (ADR-10) | [web/README.md](web/README.md) |
| `ai/` | FastAPI | 추론 전용(Vision · LLM 코칭), Spring만 호출 (ADR-11) | [ai/README.md](ai/README.md) |
| `ml/` | 학습·평가 | datasets · training · evaluation · registry · guard · detection, MLflow (ADR-11) | [ml/README.md](ml/README.md) |
| `contracts/` | API 계약 | `openapi.json` · `ai-openapi.json` — 빌드 산출물, 손 편집 금지 (ADR-09) | — |
| `infra/` | 실행 환경 | docker compose · nginx · 관측 스택 · 배포 스크립트 | [infra/README.md](infra/README.md) |
| `docs/` | 문서 | 기획서 · ADR · 요구사항 · 설계 · 운영 · 협업 규칙 | [docs/README.md](docs/README.md) |
| `convention/` | 협업 컨벤션 | Git 컨벤션 · Jira 컨벤션 · 문서 쓰기 컨벤션 | [convention/README.md](convention/README.md) |
| `scripts/` | 저장소 공통 도구 | `jira/` Jira 업무 생성, `agent_records/` 에이전트 기록, `load/` 부하 측정, `food_catalog/` 음식 데이터 적재, `contracts/` 계약 생성, `ai_verify/` AI 결과 검증, `race_check/` 동시성 버그 재현 | [Jira](scripts/jira/README.md) · [에이전트 기록](scripts/agent_records/README.md) |

## 로컬 실행과 검증

로컬 통합 실행(MySQL·Redis·MLflow·backend·ai·nginx)은 [infra/README.md](infra/README.md)를 본다. Android 앱 실행과 `local.properties` 설정은 [android/README.md](android/README.md)를 본다.
Secret은 커밋하지 않고 각 디렉터리의 `.env.example`에 이름만 둔다([Secret 관리 규칙](docs/secret-environment-variables.md)).

검증 명령은 저장소 루트에서 실행한다. 영역 명령은 [harness.json](harness.json)의 `verify`가 기준이다.

| 영역 | 명령 |
|---|---|
| backend | `cd backend && ./gradlew build` (종료 검증 hook은 명령마다 600초까지 기다린다, `harness.json`의 `hooks.stop_timeout_sec`) |
| web | `npm --prefix web run lint` · `npm --prefix web run format:check` · `npm --prefix web run test:run` · `npm --prefix web run build` |
| android | `android/gradlew -p android ktlintCheck :konsist-test:test` (종료 검증 hook도 이 명령만 돈다) |
| android CI 전용 | 매일 밤 `main`에서 도는 전체 검사다. `android/gradlew -p android :app:check :core:check :designsystem:check` · `android/gradlew -p android :feature:member:check :feature:meal:check :feature:workout:check :feature:coaching:check :feature:growth:check :feature:home:check` · `android/gradlew -p android :konsist-test:test`. MR은 `verify-android`가 ktlint·Konsist·debug 단위 테스트·debug lint를 돈다 |
| ai | `python -m pytest ai/tests -q` (harness.json 영역 아님, [ai/README.md](ai/README.md)) |
| ml | `python -m pytest ml -q` (harness.json 영역 아님. torch·Node가 없으면 그 테스트는 건너뛴다, [infra/README.md](infra/README.md) CI 절) |
| infra | `docker compose -f infra/docker-compose.yml --env-file infra/.env config --quiet` |
| scripts/jira | `python -m pytest scripts/jira/tests -q` |
| scripts/food_catalog | `python -m unittest scripts.food_catalog.test_preprocess -v` ([전처리·적재 절차](scripts/food_catalog/README.md)) |
| scripts/agent_records | `python -m pytest scripts/agent_records/tests -q` |
| scripts/ai_verify | `python -m pytest scripts/ai_verify/tests -q` |
| scripts/race_check | `python -m pytest scripts/race_check/tests -q` |

## 문서

| 문서 | 내용 |
| --- | --- |
| [기획서](docs/renewal/plan.md) | 기능, 사용자 여정, 아키텍처(5장), 팀과 일정(6장) |
| [결정 기록(ADR)](docs/adr/README.md) | 결정 1건당 문서 1개. 목록과 상태는 그 README의 표에 있다 |
| [협업 문서](docs/README.md) | 문서 역할, Secret 관리, AI 작업 규칙([AGENTS.md](AGENTS.md)) |
| [컨벤션](convention/README.md) | Git·Jira·문서 쓰기 컨벤션 |
| [운영 문서](docs/operations/README.md) | 배포·롤백·데모 Runbook, 인공 트래픽 운영 기준 |
