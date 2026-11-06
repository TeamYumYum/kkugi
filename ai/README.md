# ai — FastAPI 추론 서버

Spring이 내부 HTTP(`/ai/**`)로만 호출하는 추론 서버다. 폰·웹은 이 서버를 모른다(plan.md 5.2).
학습·평가 코드는 `ml/`에 있고 이 이미지에 들어가지 않는다([ADR-11](../docs/adr/0011-mlflow-and-ai-ml-split.md)).
AI·ML 트랙 담당이 맡는다([역할 분배](../docs/roles.md)). `app/schemas/` 변경은 Spring ↔ FastAPI 계약 변경이다. 그래서 AI·ML 트랙 담당과 그 기능을 쓰는 컨텍스트 관리자의 리뷰가 필수다.

## 구조

```
app/
├── main.py            FastAPI 앱, 기동 시 model_loader 실행
├── config.py          동결 RAG 실험의 기존 환경 설정(소스 해시 보존)
├── server_config.py   서버 환경 설정·공급자 기본값(Secret 기본값 없음)
├── model_loader.py    MLflow 레지스트리 "Production" → 로컬 캐시 폴백
├── routers/           health · vision · stubs(meal·routine·plan·chat, 501)
├── services/          claude_service(Claude 단일 진입점) · vision_service · meal_photo_prompt · weekly_analysis
└── schemas/           요청·응답 모델
docs/                  산식 근거(nutrition-calculation.md)
tests/                 pytest
```

## 현재 상태(1주차 골격)

| 경로 | 동작 |
|---|---|
| `GET /ai/health` | 상태, Claude 모드(mock/live), Vision 모델 버전을 찾았는지(`loaded`)와 추론할 수 있는지(`ready`) |
| `POST /ai/vision` | multipart `image`(+`top_k` 1~3)를 받아 서로 다른 음식 후보 1~3개(이름, 분류 코드, 확률)를 돌려준다. 영양과 양은 보내지 않는다. 모델이 없거나 산출물이 불완전하면 503 |
| `POST /ai/weekly-report/comment` | Spring이 계산한 지난주 숫자와 라벨을 받아 숫자 없는 해요체 코멘트(두 문장, 120자 이하)를 돌려준다. 규칙을 어기면 한 번 다시 만들고, 또 어기거나 Claude가 실패하면 502(S15P31E101-459) |
| `POST /ai/meal`·`/ai/routine`·`/ai/plan`·`/ai/chat` | 501 — 각 도메인 스토리에서 구현 |

- `claude_service.call_claude`가 LLM 호출의 유일한 입구다. 비용 로그·Vision 호출·도메인 프롬프트는
  v1 `ai/app/services/claude_service.py`에서 이식할 예정이다. `CLAUDE_MOCK`이 비었거나 `true`면
  공급자와 관계없이 고정 문구를 돌려준다.
- 공급자는 `LLM_PROVIDER`로 고른다(S15P31E101-517). 고른 한 곳만 부르고, 호출처 코드는 그대로다.
  - 비었거나 `claude`: GMS 경유 Claude. `CLAUDE_MOCK=false`인데 `GMS_API_KEY`·`GMS_BASE_URL`이 없으면 명확한 오류를 낸다.
  - `openai`: OpenAI Chat Completions. `OPENAI_API_KEY`가 필수다. 모델은 `OPENAI_MODEL`(기본 `gpt-4.1-mini`)이다.
    주간 리포트 프롬프트로 측정한 모델이 `gpt-4.1-mini`라 다른 모델, 특히 추론 모델은 측정한 뒤에 바꾼다.
    `OPENAI_BASE_URL`은 비워 두면 된다. `/v1`을 붙여 넣어도 떼고 쓴다. 사진 호출(`call_claude_vision`)은 아직 지원하지 않는다.
  - 그 밖의 값은 호출할 때 설정 오류를 낸다. 호출 로그 `claude_call`의 `provider`로 어느 쪽을 불렀는지 본다.
- 서버에 적용하거나 되돌릴 때(인프라 담당이 서버 `infra/.env`를 고친다):
  - 적용: `LLM_PROVIDER=openai`, `OPENAI_API_KEY`, `CLAUDE_MOCK=false`를 넣고 `sh infra/deploy.sh "$(git rev-parse HEAD)"`로
    다시 배포한다. 배포가 ai 컨테이너를 새 값으로 다시 만들고 ai health까지 기다린다. 손으로 `docker compose up -d`를 하지 않는다
    (블루그린 규칙, 배포 Runbook 5단계). `restart`는 `.env`를 다시 읽지 않는다. 적용 뒤 주간 리포트 코멘트 엔드포인트를 한 번 불러
    200과 문장을 확인한다. 설정이 틀려도 기동과 `/ai/health`는 통과하므로 이 호출로 확인한다.
  - 되돌리기: `CLAUDE_MOCK=true`로 두고 같은 명령으로 다시 배포한다. GMS 키가 없는 동안 `LLM_PROVIDER`만 지우면 Claude 설정 오류가 난다.
- `meal_photo_prompt`는 v1에서 실측으로 다듬은 사진 식사 Vision 프롬프트다. 근거는
  [`ml/evaluation/v1-photo-meal-findings.md`](../ml/evaluation/v1-photo-meal-findings.md).
- `weekly_analysis`는 영양소 달성률·균형 점수와 주간 리포트 수치(REQ-COACH-09)를 계산하는
  순수 함수다. 주간 리포트 `/ai` 계약이 정해지면 프롬프트 입력으로 쓴다.
- `model_loader`는 레지스트리에 닿지 못하거나 등록된 버전이 없으면 마지막 로컬 캐시
  (`MODEL_CACHE_DIR/<모델명>/current`)로 기동한다. 캐시도 없으면 모델 없이 기동한다.
  Vision 베이스 모델은 사전학습 분류기 fine-tune으로 정했다(S15P31E101-84, [ml/README.md](../ml/README.md)).
- `vision_service`는 받은 폴더(또는 그 한 단계 아래 `model/`)에서 `model.onnx`·`classes.json`·`preprocess.json`을 찾아
  onnxruntime 세션을 연다. 전처리는 `vision_preprocess`가 학습 때의 torchvision 규칙과 같은 픽셀로 맞춘다.
  `classes.json`에서는 분류 코드와 이름만 읽는다. 이름이 겹치면 서빙하지 않는다. 영양과 추정한 양은 Meal이
  음식 목록에서 가져온다([요구사항 Q-MEAL-05](../docs/requirements/meal.md)). 모델 산출물은
  `ml/training/train_classifier.py`가 만들고 `ml/registry/register.py`가 등록한다.

## 실행·검증

변수 목록은 [`.env.example`](.env.example). 저장소 루트에서:

서버의 설정 소비자는 `app.server_config.Settings`와 `load_settings()`를 사용한다.
공급자·OpenAI URL·`gpt-4.1-mini` 기본 모델은 최신 서버 계약을 유지한다. 새 공급자 필드에 기본값을 주어
이전 필드만 가진 직접 생성자도 사용할 수 있다. 키 필드는 `repr`에 표시하지 않는다.

`app.config`는 승인된 S4 오프라인 RAG의 기존 설정 계약이다. 기본 모델이 비어 있으며 RAG는 명시한
`gpt-5.4-mini-2026-03-17`만 허용한다. 이 파일과 기존 RAG 실행기 소스는 과거 승인 해시에 포함되므로 그대로 보존한다.
서버 소비자에 RAG 팩토리를 사용하거나 기존 실험 코드를 서버 gateway로 교체하지 않는다.

RAG용 키·모델은 Git에서 제외한 별도 개인 파일에 보관하고 기존 실행기의 `--env-file`로 읽는다.
이 로더는 키·모델만 설정 객체에 적용하며 프로세스 환경을 바꾸지 않는다. `OPENAI_MODEL`을 전역으로 바꾸면
서버도 같은 값을 읽으므로 서버 환경과 구분한다. 실제 키를 명령 이력·로그·테스트 결과에 출력하지 않는다.
RAG는 직접 OpenAI Responses·입력 계수와 자체 승인·예산·MockTransport 계약을 사용한다.
기존 승인·원장은 다시 쓰지 않으며 모의 통합 검증은 [호환성 문서](../ml/rag_compatibility/README.md)를 따른다.
이 구분은 설정 호환성 통합이며 `/ai/chat` 구현이나 S5 서비스 연결은 아니다.

```bash
python -m venv .venv            # 저장소 밖이나 ai/.venv(무시됨)
.venv/bin/pip install -r ai/requirements.txt
python -m pytest ai/tests -q    # 검증
cd ai && uvicorn app.main:app --reload --port 8000
```

compose로 함께 띄우는 방법은 [`infra/README.md`](../infra/README.md).
OpenAPI는 `GET /openapi.json`이다. `contracts/ai-openapi.json`은 다음 명령으로 다시 만든다. 손으로 고치지 않는다(ADR-09). CI 단계는 아직 없다.

```bash
cd ai && python -c "import json; from app.main import app; json.dump(app.openapi(), open('../contracts/ai-openapi.json', 'w', encoding='utf-8', newline='\n'), ensure_ascii=False, indent=2)"
```
