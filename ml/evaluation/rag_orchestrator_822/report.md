# 영양 채팅 v2 오케스트레이터 동등성 확인 (S15P31E101-822)

`RAG_ORCHESTRATOR=legacy`와 `lcel`이 같은 질문에 같은 검색 근거, 같은 LLM 요청, 같은 최종 응답을 내는지 확인했다.
LLM은 모의 응답(Recorder)이며 외부 호출은 하지 않았다. 공급자 설정은 `LLM_PROVIDER=xai`와 가짜 키다.

- 질문: `ml/evaluation/personalized_chat_674`의 dev 20, holdout 29, confirmation 36, root_holdout 24, 모두 109개
- 실행: `python ai/scripts/rag_orchestrator_equivalence.py --cache <MODEL_CACHE_DIR> --output <json>`(`--cache`가 없으면 합성 색인)

## 결과

| 색인 | 같은 근거 | 같은 요청 | 같은 응답 | 검색 생략 | 근거 있음 | 수정 1회 | 오류 |
|---|---|---|---|---|---|---|---|
| 실제 E5 (`e5_results.json`) | 109/109 | 109/109 | 109/109 | 60 | 16 | 36 | 0 |
| 합성 색인 (`synthetic_results.json`, seed 822) | 109/109 | 109/109 | 109/109 | 60 | 15 | 36 | 0 |

검색 생략 60개는 기록 조회이면서 조언 요청이 아닌 질문이다(기존 규칙 그대로). 수정 1회는 모의 초안이 검증을 통과하지 못해 수정 요청을 한 번 더 보낸 경우이며 두 방식에서 같았다.

## 참고 측정(이번 변경과 무관한 기존 동작)

- 라우터 정확도(로컬 E5, 라우터 코드 변경 없음): dev 19/20, holdout 27/29, confirmation 34/36, root_holdout 24/24, 불필요한 조회 0
- dev 문서 검색(0.857): TP 6 / FP 7 / FN 9

이전 기록의 holdout 28/29, FP 6과 한 개씩 다르다. 라우터·검색 코드와 임계값은 바꾸지 않았으므로 사용한 E5 캐시나 기대값 파일 차이로 본다. Grok 실호출 품질은 키를 넣은 뒤 기존 실호출 회귀로 따로 잰다.
