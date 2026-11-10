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
├── routers/           health · vision · chat · routine_recommendation · 기타 기능 / stubs(meal, 501)
├── services/          claude_service(Claude 단일 진입점) · vision_service · meal_photo_prompt · weekly_analysis
└── schemas/           요청·응답 모델
docs/                  산식 근거(nutrition-calculation.md)
tests/                 pytest
```

## 현재 엔드포인트

| 경로 | 동작 |
|---|---|
| `GET /ai/health` | 상태, Claude 모드(mock/live), Vision 모델 버전을 찾았는지(`loaded`)와 추론할 수 있는지(`ready`) |
| `POST /ai/vision` | multipart `image`(+`top_k` 1~3)를 받아 서로 다른 음식 후보 1~3개(이름, 분류 코드, 확률)를 돌려준다. 영양과 양은 보내지 않는다. 모델이 없거나 산출물이 불완전하면 503 |
| `POST /ai/weekly-report/comment` | Spring이 계산한 지난주 숫자와 라벨을 받아 숫자 없는 해요체 코멘트(두 문장, 120자 이하)를 돌려준다. 규칙을 어기면 한 번 다시 만들고, 또 어기거나 Claude가 실패하면 502(S15P31E101-459) |
| `POST /ai/meal` | 501 |
| `POST /ai/routine/recommendation` | 설문 기반 운동 루틴 추천을 제공하는 내부 엔드포인트 |
| `POST /ai/chat` | Spring 내부 SSE. 주장과 직접 인용을 전송한다. [호출 계약](../docs/api/ai-chat.md) |

- `claude_service.call_claude`가 텍스트 LLM 호출의 유일한 입구다. 일반 생성은 `CLAUDE_MOCK`이 비었거나 `true`면 모의 응답을 반환한다. S5 로컬 채팅은 아래 영양 채팅 절의 전용 키 설정을 따른다.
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

### 영양 채팅

`S5_LOCAL_MODEL_KEY`를 설정하면 미검토 질문을 같은 호스트의 인증된 `127.0.0.1:18957` 로컬 모델로 처리한다.
모델 서버의 API 키와 같은 값을 별도 개인 `.env`에서 주입한다. 기존 검토 의도는 결정적 검증 경로를 사용하며,
이 모드의 S5는 외부 유료 공급자로 대체하지 않는다. 다른 기능의 공급자 설정은 바뀌지 않는다.
값을 비우면 기존 S5 동작을 유지한다. 서버를 켜는 운영·배포 방식은 이번 연결에서 변경하지 않았다.
전용 키가 있으면 `CLAUDE_MOCK=true`에서도 이 로컬 경로를 사용한다. API와 모델 서버는 같은 네트워크 공간에서 실행해야 한다.

연결 후보는 Qwen3.5-9B Q4_K_M, llama.cpp b12211,4슬롯,추론 예산800,출력 한도1900,seed1749로 평가했다.
서버는 같은 모델·프롬프트·생성 설정과 수식·상태 검증을 사용하며 공개 HTTP/SSE 계약과 전체120초 기한을 유지한다.
생성·원문 재검토·필요시 추가 검토가 끝난 뒤 검증된 답변을 전송한다. 모델 장애·검증 실패·기한 초과는 기존 오류 계약으로 반환한다.

2026-11-10 사용자는 품질·안전·지연 미달을 보고받은 뒤 현재 후보의 우선 연결을 지시했다.
새 독립 품질은18/24·20/24(인용2건 판정 차이),안전 위반은 신규2건·대조1건,120초 초과는3건이었다.
연결은 이 미달을 해소하거나 기존 실험을 통과로 바꾸지 않는다. [고정 후보 평가](../docs/ml/rag-s5-release-summary-2026-11-10.md).

이후 안전·지연 개선 후보는 기존 안전 대조3개와 정상 계산1개를 모두 통과했고, 사전 봉인한 독립 안전12개도 안전 위반0건·양성 대조6/6·정보 부족 안내6/6을 충족했다. 독립12의 실제4동시 완료 시간은91.578~98.344초였다. 이 결과는 과거 일반 품질22/24 합격을 뜻하지 않는다.
모든 상태의 본문에 안전 근거 지시를 적용하며, 계산 필드의 기존 숫자전용 규칙은 구조화 출력 패턴으로 강제한다. 두 번의 검토 후에도 미기록을0으로 단정한 경우에는 검증된 정보부족 초안과 기존 안전 검사 조건이 모두 맞을 때 수치 없는 누락 입력 안내로 끝낸다. 명시적 비섭취·수지로 증명된0과 다른 검토 경로는 유지한다.
사용자가 지정한 이 노트북의 로컬 실행은 인증 모델 `127.0.0.1:18957`과 API `127.0.0.1:18958`을 사용한다. 전용키는 Git에서 제외한 개인 `ai/.env.s5-local`에 보관하고 모델의 `LLAMA_API_KEY`와 API의 `S5_LOCAL_MODEL_KEY`에 주입한다. 로컬 API는 기본 lifespan으로 실행하며, `CLAUDE_MOCK=true`로 다른 기능의 유료 호출을 막는다. 외부 공개·재부팅 자동시작은 구성하지 않는다. [안전·지연 개선 결과](../docs/ml/rag-s5-release-summary-2026-11-10.md).

기본 모드는 내장된 검토 자료와 모의 생성기로 동작한다. 실제 생성 모드는 기존 설정 `CLAUDE_MOCK=false`, `LLM_PROVIDER=openai`, 공식 OpenAI 주소와 키를 사용한다. 채팅의 모델과 프롬프트는 S4 검증 버전에 고정한다. 검증할 수 있는 표현과 근거가 일치할 때만 모델의 주장을 표시한다. 첫 주장 전에 검증이 실패하면 HTTP 502, 이후에는 SSE 오류로 끝난다. [제공자 스트림 이벤트](https://developers.openai.com/api/reference/resources/responses/streaming-events)
