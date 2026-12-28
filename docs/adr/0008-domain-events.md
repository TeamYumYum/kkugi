# ADR-0008: 도메인 간 통신은 도메인 이벤트 — 조회와 멱등 지급만 공개 서비스 호출

| 항목 | 값 |
|---|---|
| 상태 | 채택 |
| 결정일 | 2026-10-03 |
| 결정자 | 리뉴얼 기획 단계 팀 결정 (E 주도) |
| 개정 | 2026-11-10, 멱등 지급의 공개 서비스 호출 허용 추가 (백엔드 공통 담당 합의, S15P31E101-589); 2026-11-19, 결과 절의 재시도 테이블을 ADR-0035로 구체화 (S15P31E101-792) |
| 관련 | [기획서](../renewal/plan.md), ADR-0007, XP 등 기능 예시의 현행 적용 범위는 [ADR-0014](./0014-offline-meal-and-current-product-scope.md). 도메인 통신 방식은 유지 |

## 맥락

`운동 세션 완료` 하나가 세 도메인을 건드린다: Workout(세션 저장) → Coaching(루틴 조정·칼로리 밸런스) → Growth(XP·Streak·PR 뱃지).
도메인을 4명이 개인 수직으로 소유하므로, Workout 소유자(B)가 Growth 서비스를 직접 호출하면 B가 C의 코드를 알아야 하고 두 브랜치가 엉킨다.
모놀리스 하나(Spring)라 네트워크 메시징은 필요 없다.

## 결정

- **상태 변경의 전파는 도메인 이벤트**로 한다. Spring `ApplicationEventPublisher` + `@TransactionalEventListener(AFTER_COMMIT)`.
  - 발행 도메인은 이벤트 record만 정의한다(`domain/workout/event/WorkoutSessionCompleted`). 누가 듣는지 모른다.
  - 구독 도메인이 자기 패키지에 핸들러를 둔다(`domain/growth/event/WorkoutEventHandler`).
  - 핸들러는 **멱등**해야 한다(이벤트 ID 또는 비즈니스 키로 중복 무시).
- **단순 조회**(회원의 목표 칼로리, 오늘 세션 존재 여부 등)는 타 도메인의 **public service 메서드** 호출을 허용한다. 반환 타입은 그 도메인의 entity가 아니라 **읽기 전용 DTO/record**.
- **응답에 결과를 담아야 하는 멱등 지급**은 컨트롤러에서 타 도메인의 public service 메서드 호출을 허용한다(S15P31E101-589, 백엔드 공통 담당 합의). 여기서 지급은 회원이 받은 것을 기록으로 남기는 쓰기를 뜻한다. 세 조건을 모두 만족해야 한다.
  - 저장 **트랜잭션이 끝난 뒤에** 부른다. 지급이 실패해도 저장 응답은 정상으로 나간다.
  - **같은 요청이 다시 와도 두 번 주지 않는다.** 이미 받았으면 조회에서 빠지거나 유일 제약이 막아야 한다.
  - 부르는 쪽과 불리는 쪽이 **서로 기대지 않는다.** 불리는 쪽이 부르는 쪽의 서비스를 되물으면 순환이 생긴다. 되묻지 않도록 필요한 값을 인자로 넘긴다.
- **타 도메인 Repository 직접 접근 금지.** ArchUnit으로 강제(ADR-07 규칙 2).

MVP 이벤트 목록(초안):

| 이벤트 | 발행 | 구독 |
|---|---|---|
| `MemberOnboarded` | Member | Coaching `CoachingPlanOnboardingHandler`(Program 생성)·`WeightRecordOnboardingHandler`(첫 체중 기록), Growth `MemberOnboardedHandler`(`growth.start-on-member-onboarded`, 꾸기 시작). `DurableEventPublisher`로 발행하고, 회원 ID와 온보딩 날짜를 싣는다. 세 핸들러 모두 내구 핸들러다. Kafka를 켠 서버에서는 토픽 `kkugi.member-onboarded`를 지난다(ADR-0036). 회원 하나에 한 번 발행한다 |
| `MemberWithdrawn` | Member | Meal `MealWithdrawalHandler`(사진 인식과 사진 식사의 회원 ID 삭제, 그 밖의 식사 삭제, S15P31E101-283), Workout `WorkoutWithdrawalHandler`(운동 기록·루틴·일정 삭제, S15P31E101-284), Coaching `CoachingWithdrawalHandler`·Growth `GrowthWithdrawalHandler`(자기 데이터 삭제, S15P31E101-285). 회원 하나에 한 번 발행한다(S15P31E101-282). 핸들러마다 새 트랜잭션에서 처리하고, 실패하면 회원 ID와 함께 로그만 남긴다. 탈퇴 직전에 시작해 늦게 커밋된 쓰기의 행과 핸들러 실패로 남은 행은 S15P31E101-290의 정리 배치가 처리한다 |
| `MealRecorded` | Meal | Growth `RecordBadgeAwardHandler`(`growth.badge-award-on-meal-recorded`, 식단 첫 기록 뱃지와 누적 단백질 뱃지 지급, S15P31E101-790). 새 식사를 저장했을 때만 `DurableEventPublisher`로 발행한다. 초안의 Coaching(오늘 칼로리·마지막 끼니 조건) 구독과 Growth XP·Streak 구독은 아직 없다 |
| `MealChanged` | Meal | Growth `RecordBadgeAwardHandler`(`growth.badge-award-on-meal-changed`, 누적 단백질 뱃지 지급, S15P31E101-790). 식사 수정과 높은 저장 순번의 재전송에서 `DurableEventPublisher`로 발행한다. 같거나 낮은 순번의 재전송과 거절된 수정에는 발행하지 않는다 |
| `MealCorrected` | Meal | Admin/ML(수정 데이터 적재) |
| `WorkoutSessionCompleted` | Workout | Coaching(`coaching.judge-week-on-workout-completed`, 주간 운동 목표 판정, S15P31E101-259), Growth `RecordBadgeAwardHandler`(`growth.badge-award-on-workout-completed`, 운동 첫 기록 뱃지와 누적 볼륨 뱃지 지급, S15P31E101-790). 새로 저장했을 때만 `DurableEventPublisher`로 발행하고 재전송·충돌에는 발행하지 않는다. 초안의 Coaching adjust 호출·칼로리 밸런스와 Growth XP·Streak·PR 뱃지 구독은 아직 없다. 운동 스트릭은 Growth가 `WeeklyWorkoutGoalJudged`로 센다(ADR-0015) |
| `WeightRecorded` | Coaching | Coaching 내부(추세 재조정) |
| `DailyGoalJudged` | Coaching | Growth `DailyGoalJudgedHandler`(`growth.streak-on-daily-goal-judged`, 식단 Streak). `DurableEventPublisher`로 발행한다(S15P31E101-814). 달성하지 못한 날도 발행한다. 초안 이름 `DailyGoalAchieved`에서 바꿨다(S15P31E101-167) |
| `WeeklyWorkoutGoalJudged` | Coaching | Growth `WeeklyWorkoutGoalJudgedHandler`(`growth.streak-on-weekly-workout-goal-judged`, 운동 Streak). `DurableEventPublisher`로 발행한다(S15P31E101-815). 진행 중인 주는 달성했을 때 바로, 미달성은 주 마감 때 발행한다. 같은 회원·주는 한 번만 발행한다(S15P31E101-259) |

## 근거

- **발행자는 구독자를 모른다.** B는 이벤트 record 하나만 정의하고 끝. C·D가 각자 브랜치에서 핸들러를 추가한다. 스토리가 도메인 경계에서 끊긴다.
- `AFTER_COMMIT`이면 세션 저장이 롤백됐을 때 XP가 올라가는 일이 없다. 핸들러 실패가 원 트랜잭션을 깨지 않는다(v1 ADR "no-transactional-on-external-calls"와 같은 교훈).
- 조회까지 이벤트로 하면(요청-응답을 이벤트로 흉내) 코드가 비틀린다. 동기 조회는 직접 호출이 맞다 — 단 Repository가 아니라 service를 통해, entity가 아니라 DTO를 받는다.
- 지급 결과를 저장 응답에 담아야 하면 이벤트로는 할 수 없다. `AFTER_COMMIT` 핸들러는 커밋 뒤에 따로 돌아, 지급이 끝났을 때는 응답이 이미 떠난 뒤다. 그래서 이 경우만 컨트롤러의 직접 호출을 허용한다.

## 고려한 대안

- **전부 직접 서비스 호출**: 단순·디버깅 쉬움. 도메인 결합 ↑, 브랜치 충돌 ↑, 수직 소유 이점 감소. 기각.
- **전부 이벤트(조회 포함)**: 순수하지만 동기 조회를 이벤트로 흉내 내면 비틀림. 기각.
- **Kafka/RabbitMQ**: 모놀리스 하나에 브로커 추가는 과함. 후속에 서비스 분리 시 이벤트 record를 그대로 메시지로 승격 가능. 기각(지금은). 온보딩 완료 이벤트에 한해 [ADR-0036](./0036-onboarding-events-over-kafka.md)이 이 판단을 바꿨다.

## 결과

- 핸들러가 외부 호출(FastAPI adjust, FCM)을 하므로 요청 스레드가 아닌 곳에서 돌리고, 실패는 발행 기록으로 다시 처리한다([ADR-0035](./0035-durable-domain-event-publication.md)). 핸들러에 `@Async`는 쓰지 않는다. 대기열이 차면 요청 스레드가 핸들러를 실행해 연결 풀이 고갈되기 때문이다([ADR-0036](./0036-onboarding-events-over-kafka.md)). 1주차 D가 공통 이벤트 인프라(`global/event/`)를 만든다.
- 디버깅: 현재 컨텍스트 사이의 관계는 [컨텍스트 맵](../design/context-map.md)을 따른다. 통신 방식과 핸들러 규칙은 유지한다.
- 테스트: 발행 도메인은 "이벤트가 발행됐는가"만, 구독 도메인은 "이벤트를 받으면 상태가 바뀌는가"만 테스트. 통합은 E2E로.
