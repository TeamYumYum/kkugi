# ADR-0037: 영양 채팅 v2의 LCEL 전환을 요청 비율로 나눠 올리고 경로별 지표로 판단한다

| 항목 | 값 |
|---|---|
| 상태 | 채택 |
| 결정일 | 2026-12-01 |
| 결정자 | AI 담당. 업무 S15P31E101-823 |
| 관련 | [ADR-0036](./0036-xai-provider-and-lcel-chat-orchestration.md)의 결정 3(`RAG_ORCHESTRATOR`)을 보완한다. 절차는 [LCEL 비율 전환 Runbook](../operations/runbooks/rag-lcel-rollout.md) |

## 맥락

- ADR-0036의 `RAG_ORCHESTRATOR=legacy|lcel`은 서버 전체를 한 번에 바꾼다. 실호출에서 lcel이 같은 품질을 내는지 일부 요청으로 먼저 확인할 방법이 없다.
- 모의 LLM 동등성(109문항)은 요청과 응답이 같음을 보였지만 실제 공급자의 지연·오류, 실제 질문의 근거 분포는 재지 않았다.
- `lcel`만 단계별 지연(`chat_stage_timing`)을 남기고 legacy에는 지표가 없어 두 경로를 같은 기준으로 비교할 수 없다.
- ai 서버에는 Prometheus 같은 지표 수집이 없다. 로그는 compose의 컨테이너 로그로 남는다.

## 결정

1. `RAG_ORCHESTRATOR`에 `auto`를 더하고 기본값으로 한다. `auto`는 `RAG_LCEL_RATIO`(0~100 정수, 기본 0) 비율의 요청을 lcel로 보낸다. 기본값에서는 모든 요청이 legacy라 동작이 같다.
   - `legacy`·`lcel`은 비율과 상관없이 모든 요청을 그 경로로 보낸다. 롤백 스위치이며, 강제 모드에서는 비율 값이 잘못돼도 읽지 않는다.
   - 그 밖의 오케스트레이터 값이나 0~100 정수가 아닌 비율은 채팅만 RAG_NOT_READY 503으로 막는다. 경고 로그에는 변수 이름만 남긴다.
2. 분기는 결정적이다. `sha256("kkugi-rag-lcel-canary-v1:" + 롤아웃 키)`의 앞 8바이트를 100으로 나눈 나머지(버킷)가 비율보다 작으면 lcel이다.
   - 롤아웃 키는 선택 헤더 `X-Rollout-Key`(영숫자와 `._:-`, 1~128자)다. 없으면 `X-Request-Id`다. 키 원문은 로그에 남기지 않고 버킷만 남긴다.
   - 같은 키는 늘 같은 버킷이라, Spring이 회원마다 고정된 키(회원 ID의 해시 등)를 보내면 회원은 한 경로에 머문다. 비율을 올리면 버킷이 legacy에서 lcel로만 옮겨 가므로 전환 중에 회원이 두 경로를 오가지 않는다.
   - 무작위 샘플링 대신 해시를 쓴 이유는 같은 회원의 연속 질문이 다른 경로의 답을 섞어 받지 않게 하고, 문제가 된 요청의 경로를 버킷으로 재현하기 위해서다.
3. lcel에서 `ChatFailure`와 기한 초과(`TimeoutError`)가 아닌 예외가 나면 그 요청만 legacy로 다시 답한다. `chat_lcel_fallback` 경고와 지표의 `fallback`에 예외 유형만 남긴다.
   - `ChatFailure`는 같은 초안에 legacy도 내는 코드라(ADR-0036 동등성) 다시 돌리면 비용과 지연만 두 배가 된다. 그래서 대체하지 않고 경로별 오류율로 비교한다.
   - 대체 실행 전에 쓴 토큰은 그 요청의 토큰에 그대로 더한다.
4. 요청마다 `chat_request_metrics` JSON 한 줄(로거 `ai.personal_chat.requests`)을 남긴다. 필드는 [Runbook](../operations/runbooks/rag-lcel-rollout.md#지표)에 있다.
   - 두 경로가 함께 부르는 계획·문맥·수정 함수와 `call_claude` 메타데이터에서 값을 모아, 같은 요청이면 두 경로가 같은 값을 낸다(테스트로 확인).
   - 질문, 이전 질문, 회원 기록, 근거·답변 원문, 롤아웃 키, API 키는 남기지 않는다.
   - `ai/scripts/rag_chat_metrics.py`가 로그를 읽어 경로별 p50/p95 지연, 오류율, 대체율, 근거 0건 비율, 라우트 분포, 토큰 합계와 lcel - legacy 차이를 출력한다.
5. Prometheus는 이번에 들이지 않는다. 지표 수집 기반이 생기면 같은 필드를 카운터·히스토그램으로 옮긴다.

## 결과

- 비율 전환은 서버 `infra/.env`의 `RAG_LCEL_RATIO`와 재배포만 필요하다. 롤백은 `RAG_LCEL_RATIO=0` 또는 `RAG_ORCHESTRATOR=legacy`다.
- Spring은 아직 `X-Rollout-Key`를 보내지 않는다. 그동안은 요청마다 독립적으로 나뉘어, 같은 회원의 질문이 두 경로로 갈 수 있다. 두 경로의 답은 같은 요청에 대해 같도록 만들어져 있어 사용자 영향은 작지만, 회원 단위 고정이 필요하면 Spring 변경을 별도 업무로 한다.
- 컨테이너 로그는 재생성하면 사라진다. 비율을 바꾸기 전에 그 단계의 로그를 파일로 저장한다(Runbook).
- 기본값을 `lcel`로 바꾸는 결정과 legacy 코드 제거는 100% 단계의 결과를 보고 별도로 한다.
