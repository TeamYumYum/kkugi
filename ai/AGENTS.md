# ai AGENTS.md

이 문서는 `ai/`에서 작업할 때 루트 `AGENTS.md`에 더하여 적용하는 기준 문서, 검증 명령, 엄격 트리거, 리뷰 관점을 정한다.
판정 단계와 플랜·리뷰 절차는 루트 5장에 있다. `ai/`는 `harness.json`의 영역이 아니므로 종료 검증 hook이 검증 명령을
대신 실행하지 않는다. 검증 명령은 직접 실행한다.

## 1. 기준 문서

- [API 공통 규약 12장](../docs/api/conventions.md): 라우터나 `schemas`를 추가하거나 바꿀 때 읽는다. Spring과 FastAPI 사이의 호출 규칙이다.
- [요구사항 명세](../docs/requirements/README.md): 기능을 구현할 때 [Meal](../docs/requirements/meal.md)(Vision 인식과 폴백),
  [Coaching](../docs/requirements/coaching.md), [Admin / ML](../docs/requirements/admin-ml.md) 중 해당 파일을 읽는다.
- [ADR-0011](../docs/adr/0011-mlflow-and-ai-ml-split.md): 모델 로딩이나 MLflow 연동을 바꿀 때, 학습 코드를 어디에 둘지 판단할 때 읽는다.
- [ai/README.md](README.md): 로컬 실행 환경을 준비할 때 읽는다. Secret 관리(로컬 실제 값은 Git에서 제외한 `.env` 계열 파일에만 둔다)는
  [Secret 규칙](../docs/secret-environment-variables.md)을 따른다.

## 2. 검증

저장소 루트에서 실행한다. 전제 조건은 Python 3.12 이상과, 가상 환경에서 실행한 `pip install -r ai/requirements.txt`이다.

- 작업 중 빠른 확인과 작업 완료 전 필수: `python -m pytest ai/tests -q`를 실행한다. compose 설정을 바꿨으면
  `docker compose -f infra/docker-compose.yml --env-file infra/.env config --quiet`도 실행한다.
- CI 전용: 없다. MR 파이프라인이 `ai/` 변경에 pytest를 돌린다(`.gitlab-ci.yml`). `contracts/ai-openapi.json`을 내보내는 단계는 아직 없다.

## 3. 엄격 트리거

diff나 플랜에 다음 중 하나라도 있으면 엄격 판정이다. 테스트 코드와 테스트 리소스만 바꾼 변경은 트리거로 보지 않는다.

1. `app/schemas/`를 변경하는 경우다. Spring과 FastAPI 사이의 계약 변경이므로 AI·ML 트랙 담당과 그 기능을 쓰는 컨텍스트 관리자의 리뷰가 필수다(ADR-0009·0011, Git 컨벤션 4장).
2. `app/services/claude_service.py`를 변경하는 경우다. Claude 호출의 유일한 입구이며, 프롬프트와 비용이 바뀐다.
3. `app/model_loader.py`를 변경하는 경우다. 레지스트리 폴백 규칙에 영향을 준다(ADR-0011).
4. `requirements.txt`, `Dockerfile`, `.env.example`을 변경하는 경우다. 의존성, 이미지, 환경 변수 계약이 바뀐다.
5. 새 라우터를 추가하거나 기존 501 스텁을 구현하는 경우다. 계약 문서와 `contracts/ai-openapi.json`의 갱신이 따른다.
6. 업무 DB나 파일 시스템에 쓰는 코드를 추가하는 경우다. FastAPI는 업무 DB에 쓰지 않으므로(ADR-0011), 쓰기가 필요하면 Spring으로 옮긴다.

## 4. 이 영역에서 특히 볼 관점

[리뷰 템플릿](../docs/templates/review.md) 3장의 공통 관점에 다음 확인 사항을 덧붙인다. [사람]

- `schemas`와 Spring `infrastructure/ai` 클라이언트가 서로 대응하는지 확인한다.
- Claude 오류와 FastAPI 오류 본문을 그대로 밖으로 내보내지 않는지 확인한다.
- 테스트가 실제 Claude 호출 없이 mock 모드로 실행되는지 확인한다.

## 5. 영역 규칙

- 모든 LLM 호출은 `claude_service.call_claude` 하나를 거친다. 다른 모듈에서 HTTP 클라이언트로 직접 호출하지 않는다.
  공급자(Claude 또는 OpenAI)는 `LLM_PROVIDER` 설정으로 고르고, 호출처 코드는 공급자를 모른다(S15P31E101-517).
  이 규칙은 서버의 router·application·service 호출에 적용한다. 서버 설정은 `app.server_config`에서 읽는다.
  `ml/`의 승인된 S4 오프라인 RAG 실험은 기존 `app.config`와 Responses·계수·예산 원장 계약을 보존한다.
  실험 어댑터를 서버 라우터에 연결하거나 기존 승인·소스 해시를 바꾸는 것은 이 예외에 포함하지 않는다.
- 테스트와 로컬 개발은 `CLAUDE_MOCK`이 비어 있거나 `true`인 mock 모드로 실행한다. mock 모드는 크레딧을 쓰지 않는다.
- 프롬프트나 모델을 변경할 때의 eval 실행 의무는 `TODO(확인 필요: ml/evaluation/에는 아직 코드가 없다. AI·ML 트랙 담당이 Vision 베이스 모델을 결정한 뒤 정한다)`이다.
- 지연시간과 비용 기준은 `TODO(확인 필요: API 규약 12장의 타임아웃은 가정값이다. AI·ML 트랙 담당과 백엔드 공통 담당이 확정한다)`이다.
- 사진과 신체 정보의 처리 규칙(보관 기간, 로그 제외, Claude로 보내는 범위)은 `TODO(확인 필요: AI·ML 트랙 담당이 정하고 요구사항 공통에 반영한다)`이다.
