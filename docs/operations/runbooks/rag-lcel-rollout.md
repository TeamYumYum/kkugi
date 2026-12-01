# Runbook — 영양 채팅 LCEL 비율 전환

| 항목 | 값 |
|---|---|
| 상태 | 초안. 실제 공급자 키를 넣은 배포 전 |
| 적용 상황 | `/ai/chat/v2`를 legacy에서 LangChain LCEL 경로로 옮기거나 되돌릴 때 |
| 원칙 | 0 → 10~20 → 50 → 100 순서로 올리고, 각 단계에서 같은 기간의 lcel과 legacy를 비교해 기준을 만족할 때만 다음 단계로 간다. 기준을 넘으면 바로 되돌린다 |
| 관련 | [ADR-0037](../../adr/0037-rag-lcel-canary-rollout.md), [ADR-0036](../../adr/0036-xai-provider-and-lcel-chat-orchestration.md), [배포](./deploy.md), [롤백](./rollback.md), S15P31E101-823 |

## 설정

| 변수 | 값 | 뜻 |
|---|---|---|
| `RAG_ORCHESTRATOR` | 비움 또는 `auto`(기본) | `RAG_LCEL_RATIO` 비율로 나눈다 |
| | `legacy` / `lcel` | 비율과 상관없이 모든 요청을 그 경로로 보낸다. 롤백 스위치 |
| `RAG_LCEL_RATIO` | 0~100 정수(기본 0) | `auto`일 때 lcel로 보낼 요청 비율. 그 밖의 값은 채팅이 RAG_NOT_READY 503 |

- 분기 키는 `X-Rollout-Key` 헤더, 없으면 `X-Request-Id`다. 같은 키는 늘 같은 경로이고, 비율을 올리면 legacy에서 lcel로만 옮겨 간다. 지금 Spring은 헤더를 보내지 않아 요청마다 나뉜다.
- lcel에서 예상 밖 예외가 나면 그 요청은 legacy가 답하고 `fallback=true`로 기록된다.

## 지표

요청마다 `INFO:ai.personal_chat.requests:{"event": "chat_request_metrics", ...}` 한 줄이 남는다.

| 필드 | 뜻 |
|---|---|
| `selected` / `orchestrator` | 비율이 고른 경로 / 실제로 답한 경로(대체 실행이면 legacy). `mock`은 `CLAUDE_MOCK=true` |
| `mode`, `ratio`, `bucket`, `rolloutKey` | `forced`·`ratio`·`mock`, 적용 비율, 0~99 버킷, 키 출처(`header`·`request_id`). 키 원문은 남기지 않는다 |
| `route`, `period` | `general`·`diet`·`workout`·`both`·`clarify`, `today`·`recent7`·`lastWeek` |
| `latencyMs` | 요청 본문 검증 뒤부터 결과가 정해질 때까지 |
| `outcome`, `status`, `errorType` | `ok`·`error`, 답변 상태, 오류 코드(`GENERATION_FAILED` 등) 또는 예외 유형(`CancelledError`는 끊김·기한) |
| `fallback`, `fallbackError` | lcel이 실패해 legacy가 답했는지, 그 예외 유형 |
| `retrievalSkipped`, `evidenceCount`, `zeroEvidence` | 검색 생략 여부, 코사인 0.857 이상으로 남은 문서 수, 검색했는데 0건이었는지(생략이면 null) |
| `repairAttempted`, `llmCalls`, `inputTokens`, `outputTokens` | 수정 1회 시도 여부, 공급자 호출 수, 공급자가 준 토큰 합(안 주면 null) |
| `provider`, `model` | `LLM_PROVIDER`와 실제 호출 모델 |

질문, 회원 기록, 근거·답변 원문, 롤아웃 키, API 키는 남지 않는다.

## 사전 조건

- 공급자가 실호출로 동작한다: `infra/.env`에 `CLAUDE_MOCK=false`, `LLM_PROVIDER`(예: `xai`)와 그 키가 있고, 배포 뒤 앱에서 영양 채팅 1회가 실제 답을 낸다. `/ai/health`는 설정이 틀려도 통과하므로 health만 보지 않는다.
- `infra/.env`의 `RAG_ORCHESTRATOR`가 비었거나 `auto`다. `legacy`로 적혀 있으면 비율을 올려도 모두 legacy다.
- 서버 SSH와 `infra/.env` 수정 권한(인프라 담당).

## 로그 저장과 집계

컨테이너를 다시 만들면 이전 로그가 사라진다. `infra/deploy.sh`는 비율 변경이 아니어도 배포마다 ai를 다시 빌드·생성하므로, 전환 기간에는 **비율을 바꾸거나 어떤 배포든 하기 전에** 현재 단계의 로그를 저장한다.

```bash
mkdir -p ~/rag-rollout
docker compose --env-file infra/.env logs --no-color ai > ~/rag-rollout/ai-ratio<현재 비율>-$(date +%Y%m%d-%H%M).log
python3 ai/scripts/rag_chat_metrics.py ~/rag-rollout/ai-ratio<현재 비율>-*.log
# 호스트에 python3가 없으면
docker run --rm -i -v "$PWD/ai/scripts:/s:ro" python:3.12-slim python /s/rag_chat_metrics.py < ~/rag-rollout/<파일>
```

출력은 경로별 요청 수, p50/p95 지연, 오류율·코드, 대체율, 근거 0건 비율, 수정 비율, 라우트·상태 분포, 토큰과 `lcel - legacy` 차이다. `--json`은 같은 내용을 JSON으로, `--group orchestrator`는 실제로 답한 경로로 묶는다.

## 절차

각 단계는 `infra/.env`의 `RAG_LCEL_RATIO`를 바꾸고 [배포 Runbook](./deploy.md)대로 `sh infra/deploy.sh "$(git rev-parse HEAD)"`를 실행한다. 손으로 `docker compose up -d`를 하지 않는다.

| 단계 | 비율 | 최소 관찰 | 목적 |
|---|---|---|---|
| 0 | 0 | 1일 또는 legacy 50건 | 기준선. 이 브랜치가 배포돼 지표가 남고 실호출이 되는지 확인 |
| 1 | 10~20 | 3일, lcel 50건 이상 | 실호출에서 lcel 결함 찾기 |
| 2 | 50 | 3일, lcel 100건 이상 | 같은 기간 두 경로를 비슷한 규모로 비교 |
| 3 | 100 | 7일 | lcel만으로 운영. legacy 비교값은 단계 2를 쓴다 |

트래픽이 적어 최소 건수를 못 채우면 기간을 늘리거나 팀원 사용으로 채우고, 실제 기간과 건수를 결과에 그대로 적는다.

### 다음 단계로 가는 기준(같은 기간 lcel 대 legacy, 모두 만족)

- 대체율 1% 이하이고, 대체가 있었다면 `fallbackError` 원인을 확인해 고쳤거나 무해함을 설명할 수 있다.
- 오류율 차이(lcel - legacy) +2%p 이하. `CHAT_TIMEOUT`·`GENERATION_FAILED`가 lcel에만 몰리지 않는다.
- p95 지연이 legacy의 1.1배 이하, 또는 차이가 300ms 이하.
- 근거 0건 비율 차이 ±5%p 이내. 두 경로는 같은 검색을 쓰므로 차이가 크면 결함이다.
- 요청당 평균 토큰 차이 ±10% 이내.
- 단계 동안 lcel 경로에 대한 사용자 결함 신고가 없다.

### 바로 되돌리는 기준(하나라도 해당)

- 대체율 5% 초과, 또는 같은 `fallbackError`가 짧은 시간에 반복된다.
- 오류율 차이 +5%p 초과, 또는 p95가 legacy의 1.5배 초과.
- 로그에 질문·회원 기록·키가 남은 것이 보인다.
- 사용자에게 보이는 lcel 결함이 확인됐다.

## 롤백

1. `infra/.env`에서 `RAG_ORCHESTRATOR=legacy`(또는 `RAG_LCEL_RATIO=0`)로 바꾼다. 그 전에 현재 로그를 저장한다.
2. `sh infra/deploy.sh "$(git rev-parse HEAD)"`로 다시 배포한다. 코드 롤백은 필요 없다.
3. 새 로그에서 `selected`가 모두 `legacy`인지 집계로 확인한다.
4. 원인을 업무 항목으로 남기고, 고친 뒤 단계 1부터 다시 시작한다.

## 완료 확인과 기록

- 단계마다 비율, 기간, 경로별 요청 수, p50/p95, 오류율, 대체율, 근거 0건 비율, 판단(진행·유지·롤백)과 이유를 팀 채널과 업무 항목에 남긴다.
- 100% 단계를 마치면 기본값을 `lcel`로 바꿀지, legacy를 지울지를 결과와 함께 별도 ADR로 결정한다.
