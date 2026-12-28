# 메모리 실행기 작업의 유실 허용 판정

backend에서 메모리 queue로만 넘기는 작업은 12개이고, 그중 Growth 스트릭과 성장 시작에 쓰는 이벤트 핸들러 3개는 내구 이벤트로 옮겨야 한다.
나머지 9개 가운데 3개는 DB 기록이 있어 이미 안전하다. 6개는 사라져도 다음 조회, 주 마감 판정, 만료 시각, 알림 정책이 결과를 메운다.
요청에 묶인 비동기 처리 1개(영양 상담 SSE)는 따로 분류했고, 사라져도 된다.

이 문서는 2026-11-29 기준 `main`(ef4f03b1)의 코드를 읽고 판정한다(S15P31E101-813). 코드가 바뀌면 이 문서를 고치거나 지운다.
옮김 판정 가운데 5번(하루 목표 판정)은 S15P31E101-814에서, 6번(주간 운동 판정)은 S15P31E101-815에서, 3번(성장 시작)은 S15P31E101-816에서 내구 이벤트로 옮겼다.
허용으로 판정한 1번(코칭 계획), 2번(시작 체중), 4번(주간 운동 판정)도 [ADR-0036](../adr/0036-onboarding-events-over-kafka.md)에서 내구 이벤트로 옮겼다. 유실 때문이 아니라, 대기열이 차면 요청 스레드가 이 핸들러를 실행해 연결 풀이 고갈되기 때문이다. 표와 개수는 옮기기 전의 상태를 적는다.

## 1. 범위와 용어

이 문서가 다루는 작업은 DB에 기록을 남기지 않고 메모리의 executor queue에만 들어가는 작업이다.
서버 종료(SIGTERM)는 배포나 slot 전환 때 일어나고, Spring graceful shutdown을 거친다.
서버 장애(SIGKILL)는 프로세스가 바로 끝나는 경우이고, 메모리 queue와 실행 중인 작업이 함께 사라진다.
`docker stop -t 35`가 35초 안에 끝나지 않은 프로세스에 SIGKILL을 보내므로, 오래 걸린 종료도 SIGKILL로 끝난다(`infra/deploy.sh`, `infra/scale-out.sh`).

판정은 다음 셋 중 하나다.

| 판정 | 뜻 |
| --- | --- |
| 이미 안전 | 작업의 상태가 DB에 남아, 서버가 꺼져도 다른 경로가 다시 실행한다 |
| 허용 | 사라져도 지금 코드의 다른 경로가 결과를 메우거나, 정책상 다시 하지 않는 작업이다 |
| 옮김 | 사라지면 회원 데이터가 영영 어긋나고 복구 경로가 없다. DB에 기록이 남는 방식으로 옮긴다 |

내구 이벤트는 [ADR-0035](../adr/0035-durable-domain-event-publication.md)의 장치다. 발행 기록(`event_publication`)을 저장과 같은 트랜잭션에 쓰고, 릴레이가 처리되지 않은 줄을 다시 전달한다.
807식 작업 테이블은 S15P31E101-807이 AI 루틴 추천에 만든 방식이다. 작업 행을 lease로 claim하고, slot이 죽으면 lease가 끝난 뒤 다른 slot이 takeover한다([Redis 적용 검토](./redis-adoption-review.md) 3장).

## 2. 실행기 목록

| 실행기 | 정의 위치 | 스레드 | queue 상한 | 거부 정책 | 종료 대기 |
| --- | --- | --- | --- | --- | --- |
| `eventExecutor` | `AsyncEventConfig` | 2(분리 모드 기본), 4(공유 모드) | 300(분리), 500(공유) | `WarnAndCallerRuns`: 넣은 스레드가 직접 실행한다. 종료 중에도 직접 실행한다 | `waitForTasksToCompleteOnShutdown=true`, `awaitTerminationSeconds=8` |
| `eventRecoveryExecutor` | `AsyncEventConfig` | 2 | 200 | `AbortPolicy` | 같다(8초) |
| `pushExecutor` | `FcmConfig` | 2 | 200 | 로그만 남기고 버린다 | `true`, 5초 |
| `lastMealRefreshExecutor` | `LastMealConfig` | 2 | 20 | `AbortPolicy` | `true`, 8초 |
| AI 루틴 추천 워커 | `AiRoutineRecommendationWorker` | poller 1, worker `executor-size`(4) | 제한 없음(`Executors.newFixedThreadPool`). 다만 빈 worker 수만큼만 claim한다 | 해당 없음 | `SmartLifecycle` phase에서 `shutdown-grace`(20초) |

분리 모드는 `kkugi.event.publication.relay-isolated`가 `true`(기본)인 경우다. `false`면 `eventRecoveryExecutor` 빈이 없고 복구 전달도 `eventExecutor`를 쓴다.

## 3. 작업별 판정

### 3.1 메모리 queue 작업

| # | 작업 | 하는 일 | queue 상한과 거부 정책 | 사라지면 생기는 일 | 다시 만들어지는 길 | 판정 | 근거 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 1 | `CoachingPlanOnboardingHandler.on(MemberOnboarded)`, `eventExecutor` | 온보딩한 회원의 코칭 계획을 만든다 | 300, 호출자 실행 | 계획이 아직 없다 | 하루 목표 조회(`DailyGoalService`)와 계획 조회(`CoachingPlanService`)가 `ensurePlan`을 불러 만든다 | 허용 | 회원이 처음 보는 화면이 계획을 만든다. 핸들러 주석도 같은 복구를 전제로 재시도를 두지 않았다 |
| 2 | `WeightRecordOnboardingHandler.on(MemberOnboarded)`, `eventExecutor` | 시작 체중을 첫 체중 기록으로 남긴다 | 300, 호출자 실행 | 첫 체중 기록 행이 없다 | 없음. 다만 `LatestWeightService`가 기록이 없으면 시작 체중을 돌려준다 | 허용 | 회원에게 보이는 최신 체중은 같다. 체중 추이 화면의 첫 점이 빠지는지는 확인 필요다 |
| 3 | `MemberOnboardedHandler.on(MemberOnboarded)`, `eventExecutor` | Growth 성장 기록을 만들어 꾸기를 시작한다 | 300, 호출자 실행 | 성장 기록(`growth_record`)이 없다. 판정 이력만 쌓이고 스트릭과 마일스톤이 반영되지 않는다 | 없음. `GrowthService.start`를 부르는 곳은 이 핸들러뿐이다 | 옮김(ADR-0035 내구 이벤트). S15P31E101-816에서 옮겼다 | 사라지면 그 회원의 성장 화면이 영영 시작되지 않는다. ADR-0035 선택 기준의 "데이터가 영영 어긋난다"에 해당한다 |
| 4 | `WorkoutSessionCompletedHandler.on(WorkoutSessionCompleted)`, `eventExecutor` | 운동 저장 직후 그 주의 주간 운동 목표를 판정한다 | 300, 호출자 실행 | 즉시 달성 판정이 빠진다 | 주 마감 판정(`WeeklyWorkoutJudgmentScheduler`)이 같은 주를 서버 저장 시각으로 다시 센다 | 허용 | 달성 표시가 주 마감까지 늦어질 뿐 빠지지 않는다. 이벤트는 이미 내구 발행이지만 이 핸들러는 일반 핸들러다 |
| 5 | `DailyGoalJudgedHandler.on(DailyGoalJudged)`, `eventExecutor` | 하루 목표 판정 결과를 식단 스트릭에 반영한다 | 300, 호출자 실행 | 그날의 스트릭 반영이 빠진다. 스트릭이 끊기고 스트릭 뱃지를 못 받을 수 있다 | 없음. Coaching은 같은 날짜를 다시 발행하지 않는다. 판정 결과는 `daily_goal`에 남아 사람이 로그로 보정할 수 있다 | 옮김(ADR-0035 내구 이벤트). S15P31E101-814에서 옮겼다 | 사라진 날의 스트릭은 다시 반영되지 않는다. 처음에는 자정에 queue가 회원 수만큼 쌓인다고 적었으나, 814의 로컬 측정(1,000명, 식사 기록 없음)에서 queue 길이는 예열 뒤 최대 1이었다. 판정이 한 스레드로 돌아 작업자 2개가 따라가기 때문이다. 그래서 한 번의 종료·장애로 잃는 범위는 처리가 밀리지 않는 한 몇 건이다 |
| 6 | `WeeklyWorkoutGoalJudgedHandler.on(WeeklyWorkoutGoalJudged)`, `eventExecutor` | 주간 운동 판정 결과를 운동 스트릭에 반영한다 | 300, 호출자 실행 | 그 주의 운동 스트릭 반영이 빠진다 | 없음. Coaching은 같은 주를 다시 발행하지 않는다. 판정 결과는 `weekly_workout_judgment`에 남는다 | 옮김(ADR-0035 내구 이벤트). S15P31E101-815에서 옮겼다 | 사라진 주의 스트릭은 다시 반영되지 않는다. 815의 로컬 측정(1,000명의 지난주 하나, 운동 기록 없음)에서 주 마감의 queue 길이는 예열 뒤 최대 1이었다. 판정이 한 스레드로 돌아 작업자 2개가 따라가기 때문이다. |
| 7 | `EventPublicationDelivery.submit`, `eventExecutor` | 내구 이벤트를 커밋 직후 핸들러에 바로 전달한다(식사·운동 뱃지, 첫 기록 뱃지 알림함) | 300, 호출자 실행. 이벤트 스레드가 아니면 핸들러를 부르지 않는다 | 바로 전달만 빠진다 | 발행 기록이 커밋되어 있어 만든 지 5초 뒤 릴레이가 다시 전달한다 | 이미 안전 | 기록이 저장과 같은 트랜잭션에 남는다(ADR-0035 결정 1·4) |
| 8 | `EventPublicationDelivery.submitRecovery`, `eventRecoveryExecutor` | 릴레이가 claim한 발행 기록을 다시 전달한다 | 200, 거부하면 슬롯을 돌려준다 | 이번 시도만 빠진다 | claim할 때 다음 시도 시각을 먼저 커밋했으므로 그 시각에 다시 집힌다 | 이미 안전 | 시도 횟수와 다음 시각이 DB에 있다(ADR-0035 S15P31E101-802 절) |
| 9 | `FcmNotifier.send` → `deliver`, `pushExecutor` | 주간 리포트, 마지막 끼니, 누적·마일스톤 뱃지, 시험 알림을 폰으로 보낸다 | 200, 버린다 | 폰 알림 하나가 오지 않는다 | 없음. 알림함 기록은 발송과 따로 DB에 남으므로 앱 알림함에는 보인다 | 허용 | 알림은 다시 보내지 않는다는 정책(Q-MEMBER-17)이 이미 정해져 있다. queue가 차도 버리는 설계와 같은 판단이다 |
| 10 | `FcmNotifier.enqueuePush`, `pushExecutor` | 첫 기록 뱃지를 폰으로 알린다(`FcmBadgeNotifier.pushFirstRecord`가 넣는다) | 200, 버린다 | 폰 알림 하나가 오지 않는다 | 없음. 알림함 기록은 내구 핸들러 `member.first-record-badge-notification`이 남긴다 | 허용 | 9번과 같다. 알림함은 7·8번 경로로 안전하다 |
| 11 | `LastMealRefreshService.submit` → `LastMealRefreshWorker.run`, `lastMealRefreshExecutor` | 마지막 끼니 "다시 추천"을 AI로 만든다 | 20, `AbortPolicy`. 거부하면 `AI_FAILED`로 정리한다 | 화면이 최대 `refresh-timeout`(2분) 동안 "추천 중"으로 남는다 | 요청 시각(`refreshRequestedAt`)이 DB에 있어 2분 뒤 만료로 보고 다시 요청을 받는다. 실패한 요청은 횟수를 쓰지 않는다 | 허용 | 회원이 다시 누르면 된다. 하루 두 번의 횟수도 줄지 않는다 |
| 12 | `AiRoutineRecommendationWorker`의 poller와 worker | AI 루틴 추천 작업을 claim해 실행한다 | 빈 worker 수만큼만 claim한다 | 실행 중인 시도가 끊긴다 | 종료 때는 남은 작업을 시도 횟수 없이 대기로 돌린다. 장애 때는 lease 90초가 끝나면 다른 slot이 takeover한다. 등록 신호(`wake`)가 사라져도 1초 주기 poll이 줍는다 | 이미 안전 | 807 작업 테이블이다. 실험에서 유실과 중복이 0건이었다([Redis 적용 검토](./redis-adoption-review.md) 3장) |

### 3.2 요청에 묶인 작업

| # | 작업 | 하는 일 | queue 상한과 거부 정책 | 사라지면 생기는 일 | 다시 만들어지는 길 | 판정 | 근거 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 13 | `NutritionChatController`의 SSE 두 경로 → `VerifiedNutritionChatGateway` → `VerifiedChatClient` 가상 스레드(worker, timer, 맥락 조회, 종료 guard) | 영양 상담 답변을 스트림으로 보낸다 | queue 없음. 요청마다 가상 스레드를 만든다. 서블릿 async 제한은 121초, 답변 예산은 120초다 | 그 답변 스트림이 중간에 끊긴다 | 회원이 다시 묻는다. 서버는 상담 내용을 저장하지 않는다 | 허용 | 결과가 응답에만 있고 DB 상태를 바꾸지 않는다. 다만 종료 대기(30초)보다 긴 답변은 배포 때 끊긴다(4장) |

### 3.3 queue 없이 커밋 뒤 같은 스레드에서 도는 작업

다음 작업은 executor queue를 쓰지 않으므로 이 문서의 판정 대상이 아니다. 다만 성질이 같아 함께 적는다.
이 작업들은 발행한 스레드에서 커밋 직후에 돈다. 그래서 SIGTERM 때는 요청과 함께 끝까지 돈다. SIGKILL 때는 커밋과 실행 사이의 짧은 틈에만 사라진다.

| 작업 | 사라지면 | 복구 경로 |
| --- | --- | --- |
| 탈퇴 핸들러 4개(`MealWithdrawalHandler`, `WorkoutWithdrawalHandler`, `CoachingWithdrawalHandler`, `GrowthWithdrawalHandler`) | 탈퇴 회원의 행이 남는다 | 매일 도는 정리 작업(`*WithdrawalCleanupScheduler`)이 다시 지운다 |
| `CoachingPlanRecalcHandler` | 재계산 대기가 켜지지 않는다 | 다음 주간 재조정이 바뀐 프로필을 반영한다 |
| `FcmNotifier.send`의 알림함 기록(`record`) | 알림함 항목이 하나 빠진다 | 없음. 첫 기록 뱃지 외의 알림함은 이 경로다 |
| `FcmBadgeNotifier.pushFirstRecord` | 10번 작업이 queue에 들어가지 않는다 | 없음. 폰 알림이라 허용한다 |

## 4. 종료(SIGTERM) 때의 처리 방침

### 4.1 지금 설정

| 항목 | 값 | 출처 |
| --- | --- | --- |
| 웹 서버 graceful shutdown | 켜짐. `server.shutdown`을 따로 정하지 않았고, Spring Boot 3.4부터 기본값이 `graceful`이다 | `application.yml`, Spring Boot 4.0.8 |
| shutdown phase 상한 | 30초(기본값). `spring.lifecycle.timeout-per-shutdown-phase`를 따로 정하지 않았다 | `application.yml` |
| Docker 강제 종료 | 35초 | `infra/docker-compose.yml` `stop_grace_period`, `deploy.sh`·`scale-out.sh`의 `docker stop -t 35` |
| AI 루틴 워커 | 웹 서버와 같은 phase에서 병렬로 20초까지 기다린 뒤 남은 작업을 대기로 돌린다 | `AiRoutineRecommendationWorker.PHASE`, `kkugi.worker.ai-routine.shutdown-grace` |
| `eventExecutor`, `eventRecoveryExecutor` | queue를 비울 때까지 8초씩 기다린다 | `AsyncEventConfig.AWAIT_TERMINATION_SECONDS` |
| `pushExecutor` | 5초 | `FcmConfig` |
| `lastMealRefreshExecutor` | 8초 | `LastMealConfig` |

### 4.2 문제

`ThreadPoolTaskExecutor` 네 개가 웹 서버 phase의 앞에서 멈추는지 뒤에서 멈추는지, 서로 나란히 기다리는지 차례로 기다리는지는 확인 필요다.
Spring 6.1부터 `ThreadPoolTaskExecutor`도 lifecycle에 참여하므로, 문서만으로 순서를 단정하지 않는다.

차례로 기다린다고 가정하면 최악의 종료 시간은 35초를 넘는다.
웹 서버 phase가 30초를 쓰고, 그 뒤 실행기 대기 8 + 8 + 5 + 8 = 29초가 이어지면 최대 59초다.
그러면 35초에 SIGKILL이 오고, 그때 queue에 남은 작업은 SIGTERM이 아니라 SIGKILL로 사라진다.

실행기가 웹 서버보다 먼저 멈추면 다른 문제가 생긴다. 웹 서버가 처리 중인 요청을 마치는 동안 넣는 작업이 거부된다.
이때 `eventExecutor`는 호출자 실행으로 요청 스레드에서 핸들러를 돌린다. `pushExecutor`는 알림을 버리고, `lastMealRefreshExecutor`는 `AI_FAILED`로 정리한다.
어느 쪽도 데이터를 망가뜨리지는 않는다. 하지만 3장의 "허용"은 이 경우의 결과까지 포함한 판정이다.

### 4.3 제안

1. 종료 순서를 테스트로 고정한다. 컨텍스트를 닫는 동안 실행기 네 개와 웹 서버 phase의 멈춤 시각을 기록해 순서와 병렬 여부를 확인한다.
2. `spring.lifecycle.timeout-per-shutdown-phase`를 `application.yml`에 명시한다. 기본값에 기대면 35초 예산의 계산 근거가 코드에 남지 않는다.
3. 1번 결과가 "차례로"이면 웹 서버 phase와 실행기 대기의 합을 35초 안에 맞춘다. 예를 들어 실행기 대기를 합쳐 5초 안으로 줄인다.
4. 3번을 할 때 옮김 판정 작업 3개를 먼저 내구 이벤트로 옮긴다. 그러면 `eventExecutor`의 queue는 이미 안전한 작업과 허용 작업만 남아, 대기를 줄여도 잃는 것이 없다.
5. 영양 상담 SSE는 30초 phase 상한보다 길 수 있다. 배포 때 끊기는 비율이 문제가 되면 nginx에서 새 연결을 먼저 빼는 순서를 검토한다. 지금은 바꾸지 않는다.

3번은 trade-off다. 대기를 줄이면 SIGKILL을 피하지만, 허용 작업(폰 알림 등)이 SIGTERM 때 더 많이 버려진다.

## 5. 옮김 작업의 후속 작업 제안

옮길 방식은 세 작업 모두 ADR-0035 내구 이벤트다. 807식 작업 테이블은 고르지 않는다.
세 작업은 이미 발행한 이벤트를 받는 핸들러이고, 발행 쪽 트랜잭션에 기록을 함께 써야 유실이 없다. 작업 테이블은 등록 API와 워커가 따로 있는 긴 작업에 맞는다.
Growth 쓰기는 회원별 잠금과 유일 제약(`uk_growth_record_member_id`, `uk_growth_daily_judgment_member_id_goal_date`, `uk_growth_weekly_judgment_member_id_week_start_date`)으로 이미 멱등하다. 그래서 ADR-0035의 중복 전달 조건을 만족한다.

| # | 제안 | 바꿀 곳 | 주의 |
| --- | --- | --- | --- |
| A(S15P31E101-814) | `DailyGoalJudged`를 내구 발행으로 바꾸고 Growth 핸들러를 `@DurableEventHandler`로 옮긴다 | `DailyGoalJudgeWriter`(Coaching), `DailyGoalJudgedHandler`(Growth) | 옮겼다. 1,000명 판정의 로컬 중앙값은 12.6초에서 14.3초로 1.14배다. 적체가 생기지 않아 릴레이가 적체를 빼는 속도는 재지 못했다. `EventRetry`는 교착을 빨리 다시 시도하려고 남겼다 |
| B(S15P31E101-815) | `WeeklyWorkoutGoalJudged`를 같은 방식으로 옮긴다 | `WeeklyWorkoutJudgeWriter`(Coaching), `WeeklyWorkoutGoalJudgedHandler`(Growth) | 옮겼다. `WeeklyWorkoutJudgeWriter`는 `REQUIRES_NEW` 트랜잭션이라 `DurableEventPublisher.publish`의 쓰기 트랜잭션 조건을 만족한다. 1,000명 주 마감의 로컬 중앙값은 22.0초에서 23.8초로 1.08배다. 적체가 생기지 않아 릴레이가 적체를 빼는 속도는 재지 못했다. 즉시 판정은 이벤트 스레드에서 돈다. 그래서 queue가 찼거나 종료 중이면 전달이 그 스레드에서 바로 돌고, 처리됨 표시가 남지 않아 릴레이가 한 번 더 전달한다. Growth가 중복을 막는다 |
| C(S15P31E101-816) | `MemberOnboarded`를 내구 발행으로 바꾸고 Growth 시작 핸들러만 `@DurableEventHandler`로 옮긴다 | `MemberOnboardingService`(Member), `MemberOnboardedHandler`(Growth), `MemberOnboarded` record | 옮겼다. 처리 시점 날짜를 쓰면 늦은 전달에서 시작일이 밀리므로 이벤트에 온보딩 날짜를 담았다. Coaching 핸들러 두 개는 일반 핸들러로 두었다. 로컬 측정(동시 10, 1,000명, 90명마다 queue를 비움)에서 온보딩 호출의 p95 중앙값은 17.5ms에서 19.1ms로 1.09배다. 쉬지 않고 온보딩하면 변경 전후 모두 queue가 차고 연결 풀이 고갈된다. 요청 스레드가 Coaching 핸들러를 직접 돌리면서 두 번째 연결을 기다리기 때문이다. 5분 상한으로 한 번씩 재면 변경 전은 165명 가운데 152명, 변경 후는 227명 모두에게 성장 기록이 생겼다 |

세 항목은 각각 하루 안에 끝날 크기다. A와 B는 Coaching과 Growth를, C는 Member와 Growth를 함께 바꾸므로 backend 엄격 판정이다(도메인 이벤트 변경, 트리거 6).
Jira 항목은 표의 키다.

4.3절의 제안 1-3은 위 세 항목과 별개의 후속 작업 하나(S15P31E101-817)로 묶는다. 이 작업도 하루 크기다.

## 6. 확인 필요

- 실행기 네 개와 웹 서버 graceful shutdown의 멈춤 순서와 병렬 여부(4.2절)
- 시작 체중 기록이 없을 때 체중 추이 화면이나 주간 재조정 계산이 달라지는지(3.1절 2번)
