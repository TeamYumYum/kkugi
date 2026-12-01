# Spring → FastAPI 내부 영양 채팅 계약

`POST /ai/chat`은 Spring 내부 소비자용 SSE API다. 폰은 아래 Spring 공개 경로만 호출한다. 업무 DB 조회·쓰기와 개인 진단·처방을 수행하지 않는다.

## Android → Spring 공개 경로

`POST /api/v1/coaching/chat/stream`은 기존 Bearer 로그인·온보딩 검사를 거친 회원용 API다. JSON 본문은 `question`이며, 공백 제거 후 1~1,000 Unicode 문자다. `Accept: text/event-stream`을 사용한다. 요청에 다른 회원 ID나 개인 기록을 넣지 않는다.

Spring은 내부 호출의 UUID를 정하고 아래 claim·done·error를 검증한 뒤 그대로 중계한다. SSE 성공에는 공통 JSON 포장을 씌우지 않는다. 첫 프레임 전 실패는 공통 `{success:false,data:null,error:{code,message}}` JSON이며, 400 입력 오류, 401 인증 실패, 403 온보딩 전 회원, 502 생성·검증·스트림 실패, 503 자료 미준비, 504 전체 기한 초과다. 부분 응답 뒤에는 error 이벤트나 비정상 EOF로 실패를 알리며 done 없는 EOF는 성공이 아니다.

대화는 서버에 저장하지 않고 자동 재전송하지 않는다. Android는 현재 화면 ViewModel의 메모리만 사용한다. `Cache-Control: no-store`와 `X-Accel-Buffering: no`를 보낸다. 서버가 Servlet I/O 단절을 관측하면 upstream을 취소한다. 첫 프레임을 기다리는 동안 단절 관측이 늦을 수 있으므로, 내부 호출의 전체 120초 기한도 항상 유지한다. 기존 인증 정책·DB·인프라 설정은 바꾸지 않는다.

## 요청

| 항목 | 조건 |
| --- | --- |
| Content-Type | application/json |
| Accept | text/event-stream 허용 |
| X-Request-Id | UUID. 모든 응답 프레임의 messageId로 사용 |
| X-Request-Timeout-Ms | 1~120000의 정수. 남은 요청 전체 예산 |
| JSON 본문 | question만 허용. 양 끝 공백 제거 뒤1~1000자 |

중복 JSON 키·추가 필드·잘못된 입력·부적합 미디어 타입은 본문 전송 전에 거부한다. 기존 인증 경계는 Spring→내부 FastAPI이며 외부 노출이나 새 인증 정책은 추가하지 않는다.

## SSE 응답

각 프레임은 event와 JSON data로 구성한다. 유효한 첫 프레임을 확보하기 전에는 HTTP200을 확정하지 않는다.

| 이벤트 | 필드와 의미 |
| --- | --- |
| claim | messageId,seq(1부터 연속),text,citations. 검증한 주장과 실제 근거 발췌 |
| done | messageId,status,claimCount,clarification,pipelineVersion. 정상 단일 종료 |
| error | messageId,code,message,lastSeq. 일부claim전송 후 실패의 단일 종료 |

citation은 evidenceId,documentId,version,title,sourceUrl,quote를 포함한다. quote는 해당 버전의 실제 원문 발췌여야 하며 인용의 식별자·출처·주장을 검증한다. 근거가 없는 수치나 안전·의학 권고를 허용하지 않는다.

status는 answered,insufficient_evidence,out_of_scope다. answered에는 검증한claim이 있고 clarification은 빈 문자열이다. 다른 상태에는claim이 없고 필요한 입력 또는 지원 범위를 clarification에 설명한다. claimCount는 실제 전송한claim수와 같아야 한다.

## 오류·기한·취소

첫 유효 프레임 전 실패는 HTTP JSON의 code,message로 반환한다. 입력 오류400/406/415/422,자료 미준비503,생성·검증 실패502,전체 기한504,내부 오류500을 사용한다. 부분 응답 뒤 실패는 HTTP상태를 바꾸지 않고 error로 끝낸다. 공급자의 오류 본문·키·입력 원문을 오류에 넣지 않는다.

연결·검색·생성·검증·전송은 같은 전체 예산을 사용하며 상한은120초다. 프레임마다 기한을 연장하지 않는다. 기한에 생산자와 공급자 연결을 취소한다. 기한 뒤 기존 오류 본문 전송만 최대50ms의 정리를 허용하며 생성·성공 응답의 예산은 늘리지 않는다. 클라이언트 연결 종료도 공급자 취소로 전파한다.

Spring은 완전하고 검증된 프레임만 중계한다. 잘못된 순번·메시지 식별자·인용·종료·UTF-8·추가 데이터는 오류로 처리한다. 내부 소비자와 공개 컨트롤러는 별도 계층으로 두며, Android가 내부 FastAPI 주소를 알지 않게 한다.

모델 호출은 claude_service.call_claude 하나를 거친다. 기본은 모의 모드이며 실제 유료 호출 없이 계약을 검증한다. 모든 유효 실호출은 E5 임베딩 검색과 외부 스트리밍 생성 1회를 사용한다. 범위·정보 부족도 같은 생성에서 판단하고, 질문별 규칙으로 생성을 우회하지 않는다. 별도 분류·계수·재검토 호출과 재시도는 없다. 로컬 생성 경로는 사용하지 않는다. OpenAPI의 생성 원본은 실행하는 FastAPI app이고 contracts/ai-openapi.json은 재생성한다.

일반 안내 claim은 실제 검색 원문의 완결된 문장과 대조한 뒤 순차 전송한다. 계산 claim은 관측·단위·계산을 검증한 뒤 전송한다. 모델이 출력한 범위 밖/입력 부족 설명도 형식과 수치 노출을 검사하며, 오류를 정상적인 정보 부족으로 숨기지 않는다.

## 개인화 채팅 v2

폰은 인증된 `POST /api/v2/coaching/chat/stream`에 현재 질문과 선택적인 직전 질문 한 건을 보낸다. Spring이 인증 정보에서 회원을 결정한다. Android는 현재 화면에서만 직전 질문을 보관한다. 질문에 필요하면 Spring이 해당 회원의 기록을 조회한다.

```json
{"question":"그럼 지난주는요?","previousQuestion":"최근 운동한 거랑 식단을 같이 보면 어때요?"}
```

Spring은 먼저 내부 `POST /ai/chat/v2/route`에 두 질문을 전송한다. AI는 로컬에서 식단·운동의 필요 여부와 기간을 판별한다. 일반 질문에는 두 종류의 기록을 모두 생략한다. 후속 질문에서 생략한 주제는 직전 질문에서 가져오고 현재 질문이 명시한 주제를 우선한다.

```json
{"diet":true,"workout":true,"period":"lastWeek","clarify":false}
```

| 기간 | Spring이 전달하는 값 |
| --- | --- |
| `today` | 한국 날짜 기준 오늘의 필요한 요약. 남은 열량은 앱과 같은 하루 목표에서 기록된 섭취량을 뺀 값이다. |
| `recent7` | 오늘을 포함한 7일 동안 질문에 해당하는 식단·운동 요약. 식사를 기록한 날과 조회 기간을 구분한다. |
| `lastWeek` | 직전 달력 주의 저장된 리포트에서 요청한 부분만 선택한다. 온보딩 주에는 리포트의 실제 집계 기간을 사용한다. |

Spring은 내부 `POST /ai/chat/v2`에 `question`, 선택적인 `previousQuestion`, 분류 결과 `route`, 구조화된 요약 `context`를 보낸다. 일반 질문에서 `context`는 빈 객체다. 회원 식별자·사진·메모·운동 세트·음식별 기록은 전송하지 않는다. 리포트 부재, 식사 미기록, 목표 미설정을 구분한다.

공개 v2 경로에서 nginx는 버퍼링을 끄고 업스트림 읽기 제한을 300초로 둔다. 앱 요청은 Spring과 AI가 공유하는 120초 기한을 적용한다.

응답 스트림의 `answer`에는 `messageId`, `seq`, 답변 본문 `text`, 실제로 사용한 문서 인용 `citations`가 들어간다. 답변 한 편의 순번은 1이다. 문서가 필요 없는 답변은 빈 인용 배열을 허용한다. 각 문서 인용의 식별자·버전·제목·주소·인용문은 v1과 같은 형식이다. 개인 기록에 관한 설명에는 외부 문서 링크를 꾸며 넣지 않는다. 정상 종료는 `done`으로 확인하고 잘못된 프레임이나 비정상 종료는 오류로 처리한다. v1의 `claim` 이벤트는 기존 앱에 계속 제공한다.

v2의 분류 결과는 회원 기록 조회 범위만 정한다. 기간이 모호하거나 해당 기록이 없어도 현재 질문을 생성 단계에 전달한다. 실제 모델은 사용자에게 보낼 답변이나 필요한 추가 질문의 전문을 작성한다. 서버는 수치·단위와 인용 원문을 검증한 뒤 같은 본문을 전송한다.

AI 내부 처리 순서는 `RAG_ORCHESTRATOR`(`auto` 기본, `legacy`, `lcel`)와 `RAG_LCEL_RATIO`(기본 0)로 고르며 이 계약의 요청·응답·오류 코드는 바뀌지 않는다. `/ai/chat/v2`는 선택 헤더 `X-Rollout-Key`(영숫자와 `._:-`, 1~128자, 한 번만)를 받아 비율 분기 키로 쓴다. 없으면 `X-Request-Id`를 쓰고, 형식이 틀리거나 두 번 오면 INVALID_INPUT 422다. 근거는 [ADR-0037](../adr/0037-rag-lcel-canary-rollout.md). 생성 공급자는 `LLM_PROVIDER`(`openai`, `xai` 등)로 고른다. 근거와 측정은 [ADR-0036](../adr/0036-xai-provider-and-lcel-chat-orchestration.md).
