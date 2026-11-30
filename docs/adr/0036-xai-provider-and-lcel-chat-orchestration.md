# ADR-0036: 영양 채팅에 xAI 공급자를 더하고 v2 처리 순서를 플래그 뒤 LangChain LCEL로 옮긴다

| 항목 | 값 |
|---|---|
| 상태 | 채택 |
| 결정일 | 2026-11-30 |
| 결정자 | AI 담당. 업무 S15P31E101-822 |
| 관련 | [ADR-0011](./0011-mlflow-and-ai-ml-split.md)의 "모든 LLM 호출은 `claude_service.py` 경유"를 유지한다. S15P31E101-517(공급자 설정), S15P31E101-674(v2 채팅) |

## 맥락

- 텍스트 생성 공급자는 `LLM_PROVIDER`로 `claude`(GMS)와 `openai` 중에서 고른다. xAI Grok도 OpenAI 호환 Chat Completions를 제공하므로 같은 입구에서 고를 수 있으면 키와 설정만으로 공급자를 바꿀 수 있다.
- Grok 추론 모델은 `stop`·`presence_penalty`·`frequency_penalty`를 거부한다. xAI에는 임베딩 모델이 없다. 검색은 로컬 E5 ONNX라 공급자와 무관하다.
- `/ai/chat/v2`의 처리 순서(검색 생략 판단 → E5 문서 검색 → 문맥 → 생성 → 검증·수정 1회)는 한 함수에 직접 짜여 있다. 단계별 지연·토큰을 보기 어렵고 단계를 바꾸려면 함수 전체를 고쳐야 한다.
- 새 의존성은 작아야 하며 Chroma 등 벡터 DB, LangChain 통합 패키지, 네트워크 임베딩은 들이지 않는다. 기존 0.857 임계값과 승인된 E5 자료는 그대로 쓴다.

## 결정

1. `LLM_PROVIDER=xai`를 더한다. `XAI_API_KEY`(필수 Secret), `XAI_BASE_URL`(기본 `https://api.x.ai`), `XAI_MODEL`(기본 `grok-4.20-0309-non-reasoning`)을 읽는다.
   - `call_claude`의 OpenAI 호환 경로를 openai와 xai가 함께 쓴다. 요청 본문은 `model`·`max_completion_tokens`·`messages`만 담는다.
   - 비용 로그 단가표에 Grok 모델을 더한다. 사진 호출은 claude만 지원한다.
2. `langchain-core`만 고정 버전으로 들인다. `app/rag_chat/lc`에 어댑터를 둔다.
   - `E5OnnxEmbeddings`: 기존 E5 인코더를 그대로 부른다.
   - `ThresholdDocRetriever`: 기존 `retrieve_evidence`(문서별 최고 조각, 0.857, 최대 3개)를 감싼다.
   - `GatewayChatModel`: `call_claude`를 감싼다. LLM 호출은 여전히 `claude_service.py` 한 곳을 지난다.
   - 프롬프트는 `ChatPromptTemplate`, 검색 생략은 `RunnableBranch`, 단계 계측은 콜백(`chat_stage_timing` 로그)으로 만든다.
3. 처리 순서는 `RAG_ORCHESTRATOR=legacy|lcel`로 고른다. 기본은 `legacy`다. 그 밖의 값은 RAG_NOT_READY 503이다.
4. 두 방식이 같은 요청을 만들고 같은 답을 내는지 모의 LLM으로 기존 평가 질문 109개에 대해 비교한다(`ai/scripts/rag_orchestrator_equivalence.py`).

## 결과

- 실제 E5 자료로 109개 모두 검색 근거·LLM 요청·최종 응답이 같았다. 결과는 `ml/evaluation/rag_orchestrator_822/`.
- 공급자 전환은 서버 `infra/.env`와 재배포만 필요하다. 주간 리포트·루틴 추천·v2 채팅이 함께 바뀐다.
- v1 `/ai/chat`과 RAG 실험 실행기는 OpenAI 전용 설정을 유지한다. 이 ADR의 플래그를 읽지 않는다.
- Grok 실호출 품질·지연은 키를 넣은 뒤 기존 실호출 회귀로 따로 잰다. 그 전에는 `legacy`와 기존 공급자를 기본으로 둔다.
- `lcel`이 실서비스에서 같은 품질을 보이면 기본값을 바꾸는 것은 별도 결정으로 한다.
