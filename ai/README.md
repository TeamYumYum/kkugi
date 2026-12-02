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
| `POST /ai/chat/v2/route` | 현재 질문과 선택적인 직전 질문을 받아 식단·운동 기록의 필요 여부, 조회 기간, 재질문 여부를 JSON으로 반환한다. |
| `POST /ai/chat/v2` | Spring이 전달한 집계값과 관련 문서로 답변 한 편을 만든다. `answer`와 `done`을 SSE로 전송한다. |

- `claude_service.call_claude`가 텍스트 LLM 호출의 유일한 입구다. 일반 생성은 `CLAUDE_MOCK`이 비었거나 `true`면 모의 응답을 반환한다. S5 로컬 채팅은 아래 영양 채팅 절의 전용 키 설정을 따른다.
- 공급자는 `LLM_PROVIDER`로 고른다(S15P31E101-517). 고른 한 곳만 부르고, 호출처 코드는 그대로다.
  - 비었거나 `claude`: GMS 경유 Claude. `CLAUDE_MOCK=false`인데 `GMS_API_KEY`·`GMS_BASE_URL`이 없으면 명확한 오류를 낸다.
  - `openai`: OpenAI Chat Completions. `OPENAI_API_KEY`가 필수다. 모델은 `OPENAI_MODEL`(기본 `gpt-4.1-mini`)이다.
    주간 리포트 프롬프트로 측정한 모델이 `gpt-4.1-mini`라 다른 모델, 특히 추론 모델은 측정한 뒤에 바꾼다.
    `OPENAI_BASE_URL`은 비워 두면 된다. `/v1`을 붙여 넣어도 떼고 쓴다. 사진 호출(`call_claude_vision`)은 아직 지원하지 않는다.
  - `xai`: xAI Grok Chat Completions(S15P31E101-822). `XAI_API_KEY`가 필수다. 모델은 `XAI_MODEL`(기본 `grok-4.20-0309-non-reasoning`),
    주소는 `XAI_BASE_URL`(기본 `https://api.x.ai`)이다. 요청은 OpenAI와 같은 형식이며 `model`·`max_completion_tokens`·`messages`만 보낸다
    (Grok 추론 모델이 거부하는 `stop`·`presence_penalty`·`frequency_penalty`는 보내지 않는다). 사진 호출은 지원하지 않는다.
    xAI에는 임베딩 모델이 없지만 검색은 로컬 E5라 영향이 없다. 비용 로그는 Grok 단가표로 계산한다.
  - 그 밖의 값은 호출할 때 설정 오류를 낸다. 호출 로그 `claude_call`의 `provider`로 어느 쪽을 불렀는지 본다.
- 서버에 적용하거나 되돌릴 때(인프라 담당이 서버 `infra/.env`를 고친다):
  - 적용: `LLM_PROVIDER=openai`, `OPENAI_API_KEY`, `CLAUDE_MOCK=false`를 넣고 `sh infra/deploy.sh "$(git rev-parse HEAD)"`로
    다시 배포한다. 배포가 ai 컨테이너를 새 값으로 다시 만들고 ai health까지 기다린다. 손으로 `docker compose up -d`를 하지 않는다
    (블루그린 규칙, 배포 Runbook 5단계). `restart`는 `.env`를 다시 읽지 않는다. 적용 뒤 주간 리포트 코멘트 엔드포인트를 한 번 불러
    200과 문장을 확인한다. 설정이 틀려도 기동과 `/ai/health`는 통과하므로 이 호출로 확인한다.
  - xAI로 바꿀 때: 서버 `infra/.env`에 `LLM_PROVIDER=xai`, `XAI_API_KEY`, `CLAUDE_MOCK=false`를 넣고 같은 명령으로 배포한다.
    OpenAI로 되돌리려면 `LLM_PROVIDER=openai`로 바꿔 다시 배포한다. 주간 리포트·루틴 추천·영양 채팅 v2가 함께 바뀐다.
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

`POST /ai/chat/v2/route`는 로컬 E5로 필요한 기록을 선택한다. Spring은 선택된 주제와 기간에 맞는 집계값만 `POST /ai/chat/v2`에 전달한다. 일반 질문에는 빈 `context`를 보낸다. AI는 관련 문서를 최대 세 개까지 사용하며, 집계값만으로 답할 때는 빈 인용 목록을 보낼 수 있다. 응답 형식과 기간 정의는 [내부 채팅 계약](../docs/api/ai-chat.md)에 있다.

`POST /ai/chat`은 기존 Spring 내부 SSE 계약을 유지한다. v1의 모든 유효 실호출은 질문 E5 임베딩 → 상위 5개 자료 검색 → 외부 스트리밍 생성 1회 → 근거·관측·수식 검증 → claim/done으로 처리한다. 생성은 `claude_service.call_claude`를 통한다. 별도 풀이·초안 재검토·재시도·로컬 생성은 없다. 일반 영양 안내·범위 밖 안내·입력 부족 재질문도 같은 검색과 생성에서 판단한다. 질문별 정규식 분류, BM25 선행 검색, 고정 답변 선택은 서비스에서 제거했다.

기본 `CLAUDE_MOCK=true`에서는 외부 호출과 E5 로딩을 하지 않는다. 실제 영양 채팅은 `CLAUDE_MOCK=false`, `LLM_PROVIDER=openai`, `OPENAI_API_KEY`, 공식 OpenAI 주소가 필요하다. 이 경로는 검증한 `gpt-5.4-2026-03-05`, reasoning none, 출력 650토큰으로 고정한다. `OPENAI_MODEL`은 다른 기능의 설정이며 이 고정 모델을 바꾸지 않는다.

`/ai/chat/v2`의 처리 순서는 `RAG_ORCHESTRATOR`로 고른다(ADR-0036). `legacy`면 기존 코드, `lcel`이면 `app/rag_chat/lc`의
LangChain LCEL 체인(계획 → 검색 생략 분기 → E5 문서 검색 0.857 → 문맥 → `call_claude` 생성 → 검증·수정 1회)이다. 두 방식은 같은 요청을
같은 공급자에 보내고 같은 답을 낸다. `lcel`은 단계별 지연·토큰을 `chat_stage_timing` 로그(로거 `ai.personal_chat.stages`) 한 줄로 남긴다(질문 본문은 남기지 않는다).
그 밖의 값이면 채팅이 RAG_NOT_READY 503이 된다. v1 `/ai/chat`과 RAG 실험 실행기는 이 설정을 읽지 않으며 OpenAI 전용이다.

비우거나 `auto`(기본)면 `RAG_LCEL_RATIO`(0~100, 기본 0) 비율의 요청만 `lcel`로 보낸다(ADR-0037). 분기 키는 `X-Rollout-Key` 헤더, 없으면 `X-Request-Id`의
해시라 같은 키는 늘 같은 경로다. `legacy`·`lcel`은 비율과 상관없이 모든 요청을 강제한다. `lcel`에서 예상 밖 예외가 나면 그 요청은 legacy가 답한다.
요청마다 `chat_request_metrics` 로그(로거 `ai.personal_chat.requests`) 한 줄이 경로, 라우트, 지연, 결과, 대체 여부, 0.857 이후 근거 수, 토큰, 공급자·모델을 남긴다.
`python ai/scripts/rag_chat_metrics.py <로그>`가 경로별로 집계한다. 전환 절차는 [LCEL 비율 전환 Runbook](../docs/operations/runbooks/rag-lcel-rollout.md).

E5는 텍스트를 벡터로 바꾸는 모델이며 답변을 생성하지 않는다. CPU ONNX Runtime과 tokenizers만 사용한다. Torch·Transformers·llama.cpp는 서비스 의존성이 아니다. 오프라인 환경에서 다음과 같이 모델을 변환한 뒤 `MODEL_CACHE_DIR/rag-chat`에 encoder.onnx, tokenizer.json, chunks.json, vectors.npy, manifest.json을 배치한다. 원본은 intfloat/multilingual-e5-small, revision 614241f622f53c4eeff9890bdc4f31cfecc418b3과 검증된 SO/e5 인덱스다. 파일은 Git에 커밋하지 않는다.

```bash
python ml/rag/export_service_embedding.py --model <E5-original> --index <SO-e5-index> --output <MODEL_CACHE_DIR>/rag-chat
```

서버는 시작 시 해시·모델 식별자를 검증하고 임베딩을 준비한다. 요청 중에는 자료를 읽기만 한다. 자료 누락·손상이면 채팅은 RAG_NOT_READY 503으로 차단하고 다른 기능은 기동한다. 입력 전체가 512토큰을 넘으면 토큰을 나누어 임베딩하며 외부 생성에는 질문 전체를 전달한다. 실제 답변은 시점 공백·중복·누적계 초기화·용기별 빈 질량과 실제 측정값을 검산한 뒤 공개한다. 오류·취소·기한 초과에는 재생성하지 않는다.

2026-11-12 사용자의 지시에 따라 기존 로컬 생성 버전을 폐기했다. `S5_LOCAL_MODEL_KEY`는 읽지 않으며 127.0.0.1:18957로 요청하지 않는다. 코드와 전용 테스트는 원본 해시와 함께 Git 제외 `plans/retired/s5-local-20261112`에 보존한다. 과거 실험 기록은 이력이며 현재 서비스 성능을 나타내지 않는다. 새 연결 결과는 `docs/ml/rag-s5-embedding-service-2026-11-12.md`에 기록한다.


일반 안내는 검색 자료의 완결된 문장을 발췌하고 실제 인용과 대조한다. 계산은 원문의 수치가 등장하는지뿐 아니라 관측의 주체·시작/종료 역할에서 독립적으로 구성한 식과 결과가 맞는지 확인한다. 증명할 수 없는 수치나 변조된 인용은 `ANSWER_VALIDATION_FAILED`로 차단하며 다시 생성하지 않는다. 입력 부족과 범위 밖 응답은 claim 없이 clarification과 done을 반환한다. 재질문에는 검증되지 않은 제품 수치나 수치 예시를 싣지 않는다.

독립된 안내 claim은 완성·검증되는 즉시 전달한다. 계산 claim은 필요한 관측 검산이 끝나야 전달하며, 공급자의 정상 종료와 EOF 검증 전에는 done을 보내지 않는다. 일부 claim 이후 실패는 error 또는 비정상 종료로 처리한다. 기본 mock은 실제 E5나 외부 API를 사용하지 않고 동일 엔진의 대역으로 명시적인 모의 부족 응답을 반환한다.

기존 규칙 코드와 고정 S4 자료는 과거 검증을 재현하기 위해 `ai/tests/legacy_rag/`로 이동했다. 서비스가 이 테스트 패키지를 import하지 않는다. 실제 E5 모델과 인덱스의 배치 경로·해시는 기존과 같다. 일반 영양 정보의 의미적 적합성과 범위 판정은 단일 생성의 품질이며, 출처 식별자 일치만으로 모든 자유 서술의 타당성이 보장된다고 해석하지 않는다.

검산은 원문 측정값의 사용 횟수를 확인하며, 시간 구간만으로 다른 사람이나 식품의 측정값을 합치지 않는다. 최종 계산 답변에도 인용이 있어야 한다. 모든 질문을 통합한 후속 구현과 평가는 [2026-11-13 기록](../docs/ml/rag-unified-embedding-2026-11-13.md)에 남긴다.
