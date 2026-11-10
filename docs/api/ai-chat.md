# Spring → FastAPI 내부 영양 채팅 계약

`POST /ai/chat`은 Spring 내부 소비자용 SSE API다. 폰·웹의 공개 경로는 이 계약에서 추가하지 않는다. 업무 DB 조회·쓰기와 개인 진단·처방을 수행하지 않는다.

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

Spring은 완전하고 검증된 프레임만 중계한다. 잘못된 순번·메시지 식별자·인용·종료·UTF-8·추가 데이터는 오류로 처리한다. 내부 소비자는 공개 Spring 컨트롤러와 별도로 구현하며 공개 경로·nginx 설정은 후속 통합에서 정한다.

모델 호출은 claude_service.call_claude 하나를 거친다. 기본은 모의 모드이며 실제 유료 호출 없이 계약을 검증한다. 선택적 로컬 모델 활성화는 별도 MR에서 연결한다. OpenAPI의 생성 원본은 실행하는 FastAPI app이고 contracts/ai-openapi.json은 재생성한다.
