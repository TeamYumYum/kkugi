# 꾸기의 Redis Pub/Sub·Streams 적용 검토

Redis Streams는 음식 사진 AI 인식에서 먼저 검토할 수 있다. 알림함과 모바일 푸시를 분리할 때는 기존 MySQL 이벤트 복구 장치를 우선 검토한다. Pub/Sub은 여러 Spring 서버에 접속한 화면에 변경을 즉시 알려야 할 때 검토한다.

이 문서는 2026-11-25 기준 코드와 기존 실험 기록을 바탕으로 적용 후보를 정리한다. 사진 인식의 운영 지연과 저녁 추천 적체는 별도로 측정하지 않았다.

## 처리 방식을 고르는 기준

| 필요한 동작 | 적용 방식 |
| --- | --- |
| 현재 연결된 화면에 변경을 알린다 | Pub/Sub으로 갱신 신호를 보낸다. 재접속한 화면은 REST로 최신 상태를 읽는다. |
| 업무 저장과 후속 처리의 접수를 함께 기록한다 | MySQL에 업무 상태와 발행 기록을 같은 트랜잭션으로 저장한다. 실패한 처리는 릴레이가 다시 전달한다. |
| 작업을 워커에 나눠 주고 중단된 작업을 이어받는다 | Streams의 컨슈머 그룹을 검토한다. 처리 완료를 기록하고 오래 멈춘 작업을 다시 가져올 수 있다. |

Pub/Sub은 구독자가 연결을 끊은 동안 메시지를 놓칠 수 있다. Streams는 항목을 보존하지만, 결과 저장 뒤 완료 확인 전에 워커가 종료되면 같은 작업이 다시 실행될 수 있다. 따라서 업무 키로 중복 실행의 영향을 막아야 한다. [Redis Pub/Sub](https://redis.io/docs/latest/develop/pubsub/) · [Redis Streams](https://redis.io/docs/latest/develop/data-types/streams/)

꾸기는 유실되면 안 되는 도메인 이벤트를 업무 데이터와 함께 MySQL에 기록한다. 첫 식사 뱃지 알림 실험에서는 새 요청이 들어오는 동안 적체 1,000건을 16.3초에 복구했다. 알림함 누락과 중복은 각각 0건이었다. 실험 범위는 알림함 저장까지였다. [이벤트 복구 결정](../adr/0035-durable-domain-event-publication.md) · [알림 복구 실험](../operations/experiments/S15P31E101-802/README.md)

## 기능별 적용 후보

| 기능 | 판단 | 적용 조건과 방식 |
| --- | --- | --- |
| 음식 사진 AI 인식 | Streams 우선 검토 | 현재 Spring은 추론 결과를 기다린 뒤 저장한다. 피크 지연과 타임아웃이 문제라면 작업 ID를 먼저 반환하고 워커에 추론을 맡긴다. [인식 서비스](../../backend/src/main/java/com/ssafy/kkugi/domain/meal/application/MealPhotoRecognitionService.java) |
| 이미지 썸네일 변환 | 기능 도입 시 Streams 검토 | 목록에서 원본 사진을 불러오는 비용이 커지면 워커에서 썸네일을 만든다. 같은 원본과 변환 규격에는 같은 결과 경로를 쓴다. |
| 개인별 저녁 추천 생성 | 배치 마감 지연 시 Streams 검토 | 현재는 잠금을 잡은 스케줄러가 매분 배치를 실행한다. 마감에 밀리면 회원별 작업으로 나눈다. 저장 직전에 당일 저녁 기록을 다시 확인한다. [저녁 추천 스케줄러](../../backend/src/main/java/com/ssafy/kkugi/domain/coaching/application/LastMealScheduler.java) |
| 알림함 저장과 모바일 푸시 분리 | 기존 이벤트 장치 우선 | 첫 기록 뱃지는 알림함 저장을 복구 가능한 핸들러로 분리했다. 보존이 필요한 알림함 저장에 이 방식을 적용할 수 있다. 푸시 재시도가 필요하면 발송 기한과 중복 정책을 정한다. [뱃지 알림 핸들러](../../backend/src/main/java/com/ssafy/kkugi/domain/member/event/FirstRecordBadgeNotificationHandler.java) |
| 작업 진행률 화면 | REST 조회 우선 | 사진 인식은 대기·처리 중·완료·실패 상태를 조회할 수 있게 한다. 여러 서버에 연결된 화면에 상태를 즉시 알려야 하면 Pub/Sub을 검토한다. |
| 알림함 배지 갱신 | 기존 조회 우선 | Android 홈은 미확인 수를 조회한다. 열린 화면에 즉시 반영해야 하면 변경 신호를 받은 뒤 미확인 수를 다시 조회한다. Pub/Sub을 쓸 때는 Spring에서 화면까지 전달하는 경로도 필요하다. [홈 화면 코드](../../android/feature/home/src/main/java/com/nyamnyam/feature/home/ui/home/HomeViewModel.kt) · [클라이언트 통신 결정](../adr/0013-rest-fcm-sse.md) |
| 재고·가격 화면 갱신 | 현재 요구사항에 적용 대상 없음 | 비슷한 후보는 음식 카탈로그가 바뀔 때 여러 서버의 로컬 캐시를 비우는 신호다. |
| 검색 인덱스 갱신 | 별도 인덱스 도입 시 검토 | 현재 음식 검색은 DB를 직접 조회한다. 별도 인덱스를 도입할 때는 기존 이벤트 장치로 갱신을 시작할 수 있다. 독립 소비자나 재생 요구가 생기면 Streams를 검토한다. [음식 검색 서비스](../../backend/src/main/java/com/ssafy/kkugi/domain/meal/application/FoodSearchService.java) |
| 대시보드용 집계 갱신 | 지연을 허용하는 통계부터 검토 | 저장 직후 표시하는 하루 합계에는 최신 식사 기록을 반영한다. 몇 분의 지연을 허용하는 통계는 조회 비용이 커질 때 미리 집계한다. [하루 식사 조회 서비스](../../backend/src/main/java/com/ssafy/kkugi/domain/meal/application/MealQueryService.java) |
| 재처리·데이터 보정 작업 | 기존 배치 우선 | 꾸기는 뱃지 소급 지급을 배치로 처리한다. 반복적인 대량 보정을 여러 워커로 나누고 중단된 작업을 이어받아야 할 때 Streams를 검토한다. [뱃지 소급 지급 스케줄러](../../backend/src/main/java/com/ssafy/kkugi/domain/growth/application/BadgeBackfillScheduler.java) |

## 음식 사진 인식의 검토 순서

1. 피크 시간에 인식 요청의 p95 응답 시간과 타임아웃 비율을 잰다.
2. 추론 시간과 추론 전후 처리 시간을 따로 잰다.
3. 요청 수명과 추론을 분리할 필요가 확인되면 작업 ID와 상태 조회를 설계한다.
4. 독립 워커와 작업 재할당이 필요하면 MySQL 작업 테이블 방식과 Streams를 비교한다.

큐를 도입하면 사용자가 HTTP 요청을 열어 둔 채 결과를 기다리는 시간을 줄일 수 있다. 추론 자체에 걸리는 시간은 별도로 개선해야 한다. Streams를 선택하면 MySQL에 작업 상태와 발행 기록을 함께 저장한다. 릴레이가 작업 ID를 전달하면 Spring 워커가 기존 경로로 FastAPI를 호출한다. 워커는 결과를 저장한 뒤 `XACK`으로 처리 완료를 기록한다. 동일 작업을 다시 받았을 때도 결과를 한 번만 반영한다. [추론 서버 호출 경계](../adr/0011-mlflow-and-ai-ml-split.md) · [Redis Streams](https://redis.io/docs/latest/develop/data-types/streams/)
