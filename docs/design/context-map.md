# 컨텍스트 맵

| 항목 | 값 |
|---|---|
| 상태 | 초안 |
| 관리 | 각 컨텍스트 관리자가 자기 컨텍스트의 관계를 고친다. 관리자는 [역할 분배](../roles.md)에 있다 |
| 관련 | [요구사항 명세](../requirements/README.md), [ADR-0007](../adr/0007-backend-feature-package.md), [ADR-0008](../adr/0008-domain-events.md), [ADR-0011](../adr/0011-mlflow-and-ai-ml-split.md), [ADR-0015](../adr/0015-coaching-judges-goals-growth-rewards.md) |

백엔드 도메인(바운디드 컨텍스트)이 서로 무엇을 주고받는지 한 장으로 보여주는 지도다. 관계가 바뀌면 현행에 맞춰 고친다.
관계를 왜 그렇게 정했는지는 ADR에 남긴다. 이 문서에는 무엇을 주고받는지와 관계의 상태를 적는다. 이벤트 이름·페이로드·기술적 전달 방식은 구현에 필요한 시점에 설계한다.

## 1. 읽는 법

- **상류와 하류**: 상류는 자기 모델이 바뀌면 상대에게 영향을 주는 쪽이다. 하류는 상류의 모델에 기대는 쪽이다. 상류와 하류는 호출 방향과 다를 수 있다. Coaching이 Meal의 섭취 합계를 조회하면 호출은 Coaching에서 Meal로 간다. 하지만 Coaching이 Meal에 기대므로 Meal이 상류다.
- **연결 방식**: 상태 변경을 알리는 연결은 이벤트로, 값을 읽는 연결은 공개 서비스 조회로 나눠 적는다. 다른 도메인의 테이블은 쓰지 않는다. 다른 도메인의 대상은 ID 값으로만 가리킨다. 이 기준은 ADR-0007과 ADR-0008에 있다. 팀이 이 기준을 다시 검토하고 있다. 그래서 이 기준에만 기대는 관계는 `결정`으로 두지 않는다.
- **관계 패턴**: 두 컨텍스트의 관리자가 서로에게 어떤 의무를 지는지를 나타낸다. 연결 방식이 "어떻게 주고받나"라면 패턴은 "상류가 바뀔 때 누가 누구에게 맞추나"다.
  - `고객-공급자`: 하류가 필요한 것을 요청하면 상류가 맞춰 준다. 상류 관리자는 공개한 조회나 이벤트를 바꾸기 전에 하류 관리자와 합의한다.
  - `순응자`: 하류가 상류의 모델을 번역 없이 그대로 따른다. 상류는 하류에 맞출 의무가 없다.
  - `부패 방지 계층`: 하류가 상류의 모델을 자기 모델로 바꾸는 번역 계층을 둔다. 상류가 바뀌어도 번역 계층만 고친다.
  - `공표된 언어`: 상류가 주고받는 형식을 문서로 공개한다. 하류는 그 형식만 본다. 구체적인 계약의 형식과 위치는 해당 관계를 구현할 때 정한다.
  - `공유 커널`: 두 컨텍스트 이상이 같은 기준이나 코드를 함께 쓴다. 바꿀 때는 함께 쓰는 쪽이 모두 합의한다.
- **상태**: `결정`은 팀이 합의한 관계다. `제안`은 근거는 있지만 팀이 아직 확정하지 않은 관계다. `초안`은 검토할 관계 후보다. 이 관계는 연결 방식이나 계약이 확정되지 않았다. `미결`은 아직 정하지 않았다.

## 2. 그림

```mermaid
flowchart LR
    Member["Member<br/>회원, 온보딩"]
    Meal["Meal<br/>식사 기록"]
    Workout["Workout<br/>루틴, 운동 기록"]
    Coaching["Coaching<br/>코칭 계획, 목표 판정"]
    Growth["Growth<br/>스트릭, 뱃지"]
    Admin["Admin<br/>예측·수정 검수"]
    Payment["Payment<br/>이용권 결제"]
    PG["infrastructure/payment<br/>결제사 앞의 번역 계층"]
    AI["infrastructure/ai<br/>FastAPI 앞의 번역 계층"]
    FCM["infrastructure/fcm<br/>알림 발송"]

    Member -- "온보딩 완료, 프로필 변경, 프로필 조회" --> Coaching
    Member -- "온보딩 완료" --> Growth
    Member -- "건강 목표 조회" --> Workout
    Meal -- "섭취 칼로리, 영양소" --> Coaching
    Workout -- "소모 칼로리, 운동 기록 저장 사실, 주간 판정용 기록 조회" --> Coaching
    Coaching -- "하루·주간 목표 판정 결과" --> Growth
    Workout -- "PR 달성" --> Growth
    Meal -- "첫 기록 뱃지 지급 요청" --> Growth
    Workout -- "첫 기록 뱃지 지급 요청" --> Growth
    Meal -- "예측·수정 쌍 조회" --> Admin
    Payment -- "결제 완료" --> Workout
    PG --> Payment
    AI --> Meal
    AI --> Workout
    AI --> Coaching
    Member -- "FCM 토큰 조회, 거절된 토큰 버리기" --> FCM
    FCM -- "발송 포트 구현" --> Meal
    FCM -- "발송 포트 구현" --> Coaching
    FCM -- "발송 포트 구현" --> Growth
```

화살표는 상류에서 하류로 향한다. 점선은 연결 방식이 아직 정해지지 않은 관계다. 모든 도메인은 Member의 회원 ID를 그대로 쓴다. 그림에서는 이 화살표를 생략했다.

루틴 조정과 예정된 운동 시각 알림은 폐기했다(2026-11-02, S15P31E101-444). 따라서 그림에는 해당 관계를 표시하지 않는다.

## 3. 컨텍스트

| 컨텍스트 | 맡는 개념 |
|---|---|
| Member | 회원, 소셜 계정, 온보딩, 프로필(신체 정보, 건강 목표), 알림을 받을 기기 |
| Meal | 식사 기록, 음식 항목, 섭취 칼로리와 영양소, 인식 결과와 회원이 고친 값, 식사 기록 리마인드 |
| Workout | 운동 목록, 온보딩 운동 종목 추천, 루틴, 운동 세션과 세트, 소모 칼로리, 볼륨, PR |
| Coaching | 코칭 계획(목표 칼로리, 영양 비율), 주간 운동 목표 횟수(코칭 계획과 따로 주별로 보존), 하루 목표와 주간 운동 목표의 달성 판정, 남은 칼로리, 체중 기록, 주간 리포트, 코칭 알림의 조건 |
| Growth | 꾸기, 식단 스트릭(일), 운동 스트릭(주), 마일스톤, 뱃지 |
| Admin | 예측·수정 쌍의 검수 결과 |
| Payment | 이용권 상품과 가격, 결제 주문, 결제 원장, 결제사와의 대사. 이용권 잔액은 Workout이 맡는다 |

컨텍스트마다 관리자가 한 명 있다. 관리자는 자기 컨텍스트의 기능을 개발한다. 관리자가 누구이고 무엇을 하는지는 [역할 분배](../roles.md)에 있다. 다른 컨텍스트에 영향을 주는 MR의 리뷰 규칙은 [Git 컨벤션 4장](../../convention/git-convention.md#리뷰어와-병합-조건)에 있다.

## 4. 관계

| 상류 → 하류 | 무엇을 주고받나 | 연결 방식 | 관계 패턴 | 근거 | 상태 |
|---|---|---|---|---|---|
| Member → 모든 도메인 | 회원 ID | ID 참조. 하류가 상류의 식별자를 번역 없이 그대로 쓴다 | 순응자 | ADR-0007, ADR-0008 | 제안 |
| Member → Coaching | 온보딩 완료, 프로필 변경, 코칭 계획에 필요한 신체 정보와 건강 목표, 시작 체중, 인공 회원 여부 | 온보딩 완료와 프로필 변경은 이벤트로 알린다. 프로필과 인공 회원 여부는 조회한다 | 고객-공급자 | REQ-COACH-01, REQ-MEMBER-05·08, Q-MEMBER-08 | 제안 |
| Member → Growth | 온보딩 완료 | 이벤트 | 순응자 | REQ-GROWTH-01 | 초안 |
| Member → Meal·Workout·Coaching·Growth | 탈퇴 사실 | 이벤트 `MemberWithdrawn`. 하류는 그 회원의 자기 데이터를 지운다. Meal은 사진 식사와 사진 인식에서 회원 ID를 지운다(Q-NF-04) | 순응자 | REQ-MEMBER-10, REQ-NF-09, Q-NF-04 | 제안 |
| Meal → Coaching | 하루 섭취 칼로리와 영양소, 기준 시각 이후 식사 여부, 음식 목록의 영양과 추천 후보 | 조회 | 고객-공급자 | REQ-COACH-04·05·08·11, ADR-0015, S15P31E101-473, S15P31E101-472(2026-11-03) | 제안 |
| Workout → Coaching | 하루 소모 칼로리, 운동 기록 저장 사실, 주간 판정용 운동 기록(종료 시각, 서버 처음 저장 시각, 전체·완료 세트 수) | 저장 사실은 이벤트 `WorkoutSessionCompleted`로 알리고, 주간 판정용 기록은 공개 조회 `WorkoutRecordQueryService.weeklyActivities`로 읽는다(S15P31E101-259). 인정 횟수 계산은 Coaching이 한다. 소모 칼로리는 조회(미구현) | 고객-공급자 | REQ-COACH-06·16, REQ-WORKOUT-25, ADR-0008, ADR-0015 | 제안 |
| Coaching → Growth | 하루 목표 판정 결과, 주간 운동 목표 판정 결과. 달성하지 못한 경우도 알린다 | 이벤트 | 순응자, 공표된 언어 | REQ-COACH-11·16, REQ-GROWTH-06·07·13, ADR-0015 | 결정 |
| Workout → Growth | PR 달성 | 이벤트 | 순응자 | REQ-GROWTH-09 | 초안 |
| Meal·Workout → Growth | 기록을 저장했다는 사실과 그 분류 | 저장 트랜잭션이 끝난 뒤 컨트롤러가 Growth 공개 서비스를 부른다. Growth는 되묻지 않고 그 분류의 첫 기록 뱃지를 준다 | 순응자 | REQ-GROWTH-08, ADR-0008, S15P31E101-589 | 결정 |
| Member → Workout | 루틴 추천에 쓸 건강 목표, AI 루틴 추천에 쓸 성별·활동량·시작 체중 | 공개 조회 `MemberProfileQueryService.findProfile`로 읽는다(S15P31E101-489·573). Coaching을 거치지 않는다. Coaching이 이미 Workout을 읽어 순환이 생기기 때문이다. Workout은 건강 목표 문자열을 자기 `RecommendationGoal`로 바꾸고, 모르는 값이면 유지로 둔다. 현재 체중은 Coaching이 가지므로 AI 추천 요청에 앱이 보낸다. 보내지 않으면 시작 체중을 쓴다(S15P31E101-573) | 부패 방지 계층 | REQ-WORKOUT-01·32, D52·D54 | 결정 |
| Payment → Workout | 결제 완료(주문 ID, 회원 ID, 상품 코드, 이용권 수) | 이벤트 `PaymentCompleted`. 발행 기록으로 전달한다. Workout은 주문 ID로 한 번만 이용권을 준다. Payment는 이용권을 어디에 쓰는지 모른다 | 순응자 | ADR-0038, ADR-0035 | 제안 |
| infrastructure/payment → Payment | 결제 승인, 조회, 거래 목록, 웹훅 서명 확인 | Payment가 `application`에 포트를 둔다. `infrastructure/payment`가 토스페이먼츠 응답을 승인됨, 거절됨, 모름으로 바꾼다 | 부패 방지 계층 | ADR-0038 | 제안 |
| Coaching → Workout | 다음 루틴의 점진적 과부하 조정 결정 | 미결 | 미결 | REQ-COACH-07, REQ-WORKOUT-26 | 폐기 (2026-11-02, 두 요구사항 폐기) |
| Meal → Admin | 검수할 예측·수정 쌍(사진 인식, 모델의 예측, 회원의 최종값, 수정 여부)과 사진 | 조회. Admin이 Meal의 공개 조회를 부른다. Admin은 Meal 테이블을 직접 읽지 않는다 | 고객-공급자 | REQ-ADMIN-03·04·05, Q-ADMIN-15, ADR-0008, S15P31E101-201 | 제안 |
| Member → infrastructure/fcm | 회원의 FCM 토큰, FCM이 거절한 토큰 버리기 | `infrastructure/fcm`이 Member 공개 조회로 회원 ID의 토큰을 읽는다. 거절된 토큰은 Member 공개 서비스로 버린다 | 고객-공급자 | REQ-MEMBER-12, ADR-0013, ADR-0022 | 제안 |
| infrastructure/fcm → Meal, Coaching, Growth | 회원에게 보내는 알림. Growth는 새 뱃지 알림(S15P31E101-616) | 알림을 보낼지 정하는 컨텍스트가 자기 `application`에 발송 포트를 둔다. `infrastructure/fcm`이 그 포트를 구현한다(ADR-0021). 그 컨텍스트는 FCM과 Member의 기기를 모른다 | 부패 방지 계층 | REQ-MEMBER-12, REQ-COACH-12, REQ-MEAL-14, ADR-0022 | 제안 |
| infrastructure/ai → Meal, Workout, Coaching | 음식 인식, AI 루틴 추천(S15P31E101-573), 코칭 계획, 루틴 조정(폐기), 추천과 리포트 문장 | FastAPI의 응답을 Spring 쪽 모델로 바꾸는 번역 계층(부패 방지 계층)을 거친다. 다른 도메인은 FastAPI를 모른다 | 부패 방지 계층 | ADR-0007, ADR-0011 | 제안 |

표 칸에 담지 못한 설명은 다음과 같다. 항목 이름은 표의 `상류 → 하류` 칸과 같다.

- Member → Coaching: 프로필이 바뀐 뒤 코칭 계획을 다시 계산할지는 Coaching이 판단한다. 현재 몸무게는 Coaching 체중 기록이 갖는다. 프로필의 몸무게는 온보딩 시작 체중이고 고칠 수 없다(S15P31E101-230·237). 주간 리포트 대상을 고를 때 Member 공개 조회 `MemberSyntheticQueryService.isSynthetic`으로 인공 회원을 뺀다(S15P31E101-791).
- Member → Meal·Workout·Coaching·Growth: 구독 핸들러는 `MealWithdrawalHandler`, `WorkoutWithdrawalHandler`, `CoachingWithdrawalHandler`, `GrowthWithdrawalHandler`다(S15P31E101-283·284·285). Growth는 판정을 쓸 때 Member 공개 조회 `MemberOnboardingStatus.isWithdrawn`으로 탈퇴 여부도 확인한다. 늦게 커밋된 쓰기와 처리 실패로 행이 남으면, 하류마다 매일 도는 정리 작업이 그 행을 다시 정리한다. 이 정리 작업은 Member 공개 조회 `WithdrawnMembers`(최근 7일 안에 탈퇴한 회원 ID)로 대상을 읽는다(S15P31E101-290).
- Meal → Coaching: 추천에 필요한 공개 조회는 [Meal 모델](./models/meal.md) 6장에 있다. 관계는 제안 상태다(S15P31E101-472·473, 2026-11-03).
- Meal → Admin: 쌍은 Meal이 조회할 때 조립한다. 검수 결과는 Admin이 사진 인식 ID로 저장한다. 회원 ID는 넘기지 않는다(Q-ADMIN-02). Admin이 이미 검수한 사진 인식 ID를 넘기면 Meal이 빼고 돌려준다([Meal 모델](./models/meal.md) 6장).
- Member → infrastructure/fcm: 기기는 Member 것이다. Member 상태는 Member 서비스만 바꾼다([Member 모델](./models/member.md) 2.2절).
- infrastructure/fcm → Meal, Coaching, Growth: 그 컨텍스트가 넘기는 것은 회원 ID와 알림 내용뿐이다. 같은 알림을 두 번 보내지 않는 일은 그 컨텍스트가 맡는다.
- infrastructure/ai → Meal, Workout, Coaching: 음식 인식은 후보 음식의 이름과 신뢰도만 주고 영양과 양은 주지 않는다. 영양과 양은 Meal이 음식 목록에서 가져온다(Q-MEAL-05).

## 5. 공통 규칙

- **하루와 한 주**: 모든 도메인이 같은 기준을 쓰는 공유 커널이다. 하루는 한국 시간 자정에 바뀐다. 한 주는 한국 시간 월요일 0시에 시작해 일요일 24시에 끝난다(REQ-NF-06).
- **한 방향 의존**: 두 도메인이 서로에게 기대는 순환을 만들지 않는다. 새 관계가 기존 화살표를 거꾸로 거스르면 경계를 먼저 다시 검토한다.
- **같은 질문은 한 곳에서 판단한다**: 목표 달성은 Coaching이, 스트릭 증감은 Growth가 판단한다(ADR-0015). 하류는 상류의 판단 결과를 다시 계산하지 않는다.

## 6. 주의할 지점

| 지점 | 내용 | 관련 |
|---|---|---|
| Coaching과 Workout 사이의 순환 (폐기한 설계) | 루틴 조정을 폐기해 Workout이 Coaching의 조정 결정을 받는 관계는 없앴다. Coaching이 Workout의 소모 칼로리와 운동 횟수를 읽는 관계는 유지한다 | REQ-COACH-06·16, REQ-COACH-07(폐기), REQ-WORKOUT-26(폐기) |
| 스트릭 리마인드 | 리마인드 조건을 Growth의 스트릭 값으로 판단하면 Coaching이 Growth에 기대게 된다. 그러면 의존이 거꾸로 흐른다. Coaching 자신의 목표 진행 상황으로 판단한다 | REQ-COACH-12, Q-COACH-12, ADR-0015 |
| 판정 뒤에 바뀐 기록 | 판정이 끝난 날짜나 주의 기록이 늦게 도착하거나 고쳐지거나 삭제되면 Coaching이 다시 판정할지와 판정 결과를 Growth가 어떻게 반영할지를 정해야 한다 | Q-COACH-11, Q-GROWTH-13, Q-MEAL-10, Q-WORKOUT-21 |
| 소모 칼로리의 기준 값 | Coaching이 소모 칼로리를 조회로 읽을지, 다른 경로로 받을지 정해야 한다. 기준 값은 하나만 둔다 | REQ-COACH-06 |
| 루틴 추천 | AI를 쓰지 않고 미리 만든 묶음을 고른다(2026-11-03). Workout은 Member 공개 조회로 건강 목표를 읽는다(S15P31E101-489) | REQ-WORKOUT-32, D52·D53 |
| 알림을 받을 기기 | 경로를 정했다(S15P31E101-360). 보내는 컨텍스트는 자기 발송 포트만 안다. 회원이 종류별로 알림을 끄는 설정(Q-COACH-13, Q-MEAL-15)을 어디에 둘지는 아직 정하지 않았다 | REQ-COACH-12, REQ-MEAL-14, REQ-MEMBER-12 |

표 칸에 담지 못한 설명은 다음과 같다. 항목 이름은 표의 `지점` 칸과 같다.

- Coaching과 Workout 사이의 순환: 루틴 조정(REQ-COACH-07, REQ-WORKOUT-26)은 2026-11-02에 폐기했다. 루틴 조정을 다시 도입하면 순환 의존을 함께 검토한다.
- 판정 뒤에 바뀐 기록: 식사는 지난 날짜의 기록을 새로 만들거나 고칠 수 없다(REQ-MEAL-09, ADR-0023). 하지만 폰의 오프라인 운동 기록은 늦게 도착할 수 있다.
- 알림을 받을 기기: `infrastructure/fcm`이 Member에서 토큰을 읽는다(4장).

## 7. 갱신

- 도메인 사이의 관계를 추가하거나 바꾸는 MR은 이 문서의 4장 표와 그림을 같은 MR에서 고친다.
- 관계를 정한 이유가 앞으로도 지켜야 할 원칙이면 ADR로 남기고, 이 문서에서는 그 ADR을 링크한다.
- 컨텍스트 사이에 알릴 사실이나 결과가 바뀌면 이 문서에 반영한다. 기존 이벤트 이름에 설계를 맞출 필요는 없다.
