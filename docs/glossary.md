# 용어집

팀원이 같은 말을 서로 다르게 이해하기 쉬운 개념을 정리한다. 각 용어가 꾸기에서 무엇을 뜻하는지,
어디까지를 포함하는지, 어떤 개념과 구분해야 하는지를 설명한다.

한 행에는 한 용어만 설명한다. 용어 칸에는 한국어 이름과 개념의 영어 이름을 함께 적는다. 번역이나 테이블·컬럼 이름의 대응만으로 의미가 충분한 항목은 넣지 않는다.
기술 식별자는 ERD와 API 계약에서, 상세 동작과 인수 조건은 연결된 요구사항에서 확인한다.
용어집에서 새로운 정책을 정하지 않는다. 미결 내용은 해당 문서의 질문을 따른다.

## 계정과 회원 정보

| 용어 | 꾸기에서의 의미 | 기준 문서 |
| --- | --- | --- |
| 회원(Member) | 꾸기에 프로필과 기록을 남기는 계정의 주체다. 같은 사람이 카카오와 구글로 각각 가입하면 서로 다른 회원으로 취급한다. | [Member: REQ-MEMBER-01·02, Q-MEMBER-02](./requirements/member.md) |
| 온보딩(Onboarding) | 가입한 회원이 건강 목표와 신체 정보를 입력하여 첫 코칭 계획을 받기 위한 절차다. 로그인을 마쳤더라도 온보딩을 완료하지 않으면 홈에 들어갈 수 없다. | [Member: REQ-MEMBER-05·06·07](./requirements/member.md) |
| 건강 목표(HealthGoal) | 회원이 코칭을 통해 지향하는 방향이다. 특정 날짜의 목표 칼로리인 하루 목표와 구분한다. 코칭 계획을 만드는 입력이다. | [Member: REQ-MEMBER-05](./requirements/member.md), [Coaching: REQ-COACH-01](./requirements/coaching.md) |
| 프로필(Profile) | 회원의 현재 닉네임, 신체 정보, 건강 목표, 프로필 그림(정해진 꾸기 그림 중 회원이 고른 것)을 담는 정보다. 날짜별 변화를 남기는 체중 기록과 구분한다. 프로필의 몸무게는 온보딩 때 입력한 시작 체중이고 고치지 않으며, 현재 몸무게는 체중 기록이 갖는다(S15P31E101-237). | [Member: REQ-MEMBER-08](./requirements/member.md) |
| 탈퇴(Account Withdrawal) | 회원이 서비스 이용을 끝내는 동작이다. 단순 로그아웃과 구분한다. 탈퇴하면 식사 사진·예측·수정 데이터는 회원과의 연결을 끊어 남기고, 그 밖의 회원 데이터는 지운다. | [Member: REQ-MEMBER-10, Q-MEMBER-09](./requirements/member.md), [공통: REQ-NF-09](./requirements/common.md) |

표 칸에 담지 못한 설명은 다음과 같다. 항목 이름은 표의 용어와 같다.

- 탈퇴: 탈퇴한 회원이 같은 소셜 계정으로 다시 로그인하면 새 회원이 된다.

## 식사 기록

| 용어 | 꾸기에서의 의미 | 기준 문서 |
| --- | --- | --- |
| 식사 기록(Meal Record) | 회원이 먹은 음식과 양, 식사 구분, 식사한 시각을 남긴 결과다. 네트워크가 연결된 상태에서만 만들어진다. 지난 날짜의 식사 기록은 새로 만들거나 고칠 수 없다. | [Meal: REQ-MEAL-07·08·09·13](./requirements/meal.md) |
| 음식 항목(Meal Item) | 한 식사 기록에 포함되는 음식 하나와 그 양이다. 식사 전체가 아니라 그 안의 구성 요소다. 음식 이름과 양을 수정하는 대상이다. | [Meal: REQ-MEAL-03·08·09](./requirements/meal.md) |
| 식사 구분(Meal Type) | 회원이 식사를 어느 끼니로 남길지 정하는 분류다. 식사한 시각과 별개의 값이다. 시각에 따라 미리 선택된 구분을 회원이 바꿀 수 있다. | [Meal: REQ-MEAL-07, Q-MEAL-08](./requirements/meal.md) |
| 예측(Prediction) | 모델이 사진을 보고 처음 제시한 음식과 양 등의 결과다. 사진에서 찾은 서로 다른 음식을 최대 3개까지 제시한다. 회원이 최종적으로 저장한 값과 구분하며, 회원이 내용을 고쳐도 비교를 위한 원래 결과가 남는다. | [Meal: REQ-MEAL-02·04, Q-MEAL-01](./requirements/meal.md) |
| 수정(Correction) | 사진 인식 결과에 대해 회원이 고쳐 저장한 값이다. 일반적인 식사 기록 편집과 구분한다. 인식된 음식을 바꾸거나 빼거나 인식되지 않은 음식을 더한 경우를 고친 것으로 보며, 양만 바꾼 것은 고친 것으로 보지 않는다. | [Meal: REQ-MEAL-03·04, Q-MEAL-11·17](./requirements/meal.md) |
| 예측·수정 쌍(Prediction–Correction Pair) | 같은 식사 사진의 모델 예측과 회원이 고쳐 저장한 값을 함께 비교하는 검수 단위다. 인식에 성공한 사진 식사마다 하나이며, 회원이 고치지 않은 식사도 수정 없음으로 포함한다. 인식에 실패한 사진으로 기록한 식사는 포함하지 않는다. | [Admin: REQ-ADMIN-04·07](./requirements/admin-ml.md), [Meal: REQ-MEAL-04, Q-MEAL-09·18](./requirements/meal.md) |

표 칸에 담지 못한 설명은 다음과 같다. 항목 이름은 표의 용어와 같다.

- 식사 구분: 종류는 아침, 점심, 저녁, 간식이다.
- 수정: 저장 후 다시 고친 값은 최종 수정값으로 반영된다.

## 운동 기록

| 용어 | 꾸기에서의 의미 | 기준 문서 |
| --- | --- | --- |
| 운동(Exercise) | 벤치프레스처럼 루틴에 넣는 종목 하나를 뜻한다. 여러 종목을 수행한 운동 세션 전체와 구분한다. | [Workout: REQ-WORKOUT-01·04](./requirements/workout.md) |
| 루틴(Routine) | 여러 번 재사용하는 운동 구성이다. 순서 있는 종목과 세트별 목표·휴식 시간을 담는다. 날짜별 수행 상태는 운동 일정이 가진다. | [Workout: REQ-WORKOUT-01·02·03](./requirements/workout.md) |
| 운동 일정(Workout Schedule) | 특정 날짜에 어떤 루틴을 수행할지 정한 예약이다. 같은 날짜에 여러 일정을 둘 수 있다. 예정일과 실제 운동 시각은 다를 수 있다. | [Workout: REQ-WORKOUT-03](./requirements/workout.md) |
| 자유 운동(Free Workout) | 루틴과 일정 없이 빈 세션을 시작해 카탈로그에서 종목을 추가하며 기록하는 방식이다. 회원이 카탈로그에 새 운동 종목을 만드는 기능은 아니다. | [Workout: REQ-WORKOUT-04·09·15](./requirements/workout.md) |
| 운동 세션(Workout Session) | 운동 시작부터 종료까지의 수행 기록 묶음이다. 시작 당시 구성과 세트별 목표, 실제 수행값·건너뜀·시각·결과를 담는다. 시작 후 루틴을 수정·삭제해도 구성은 보존한다. | [Workout: REQ-WORKOUT-09·15·17·28](./requirements/workout.md) |
| 운동 세트(Workout Set) | 종목의 기록 방식에 따라 무게·횟수, 횟수만, 시간만을 묶는 단위다. 목표와 실제 수행값을 구분한다. 종료 전에는 완료를 취소하거나 수정할 수 있다. | [Workout: REQ-WORKOUT-02·12·15](./requirements/workout.md) |
| 운동 시간(Workout Duration) | 시작부터 종료까지의 경과 시간이다. 휴식과 앱을 닫아 둔 시간을 포함한다. 일시정지는 없다. | [Workout: REQ-WORKOUT-17](./requirements/workout.md) |
| 볼륨(Volume) | 중량·횟수 세트의 무게와 횟수의 곱을 합산하는 수행량 지표다. 미수행 세트는 제외하며 부분 수행 후 건너뛴 종목의 완료 세트는 포함한다. 덤벨·편측·맨몸·보조 중량·시간 기록의 환산·제외 기준은 아직 정하지 않았다. | [Workout: REQ-WORKOUT-23, Q-WORKOUT-25](./requirements/workout.md) |
| 개인 최고 기록(PR, Personal Record) | 한 운동 종목에서 세운 개인 최고 기록이다. 세션의 볼륨이나 목표 무게와 구분하며, 최고 기록을 판정하는 기준은 미결이다. | [Workout: REQ-WORKOUT-23·31, Q-WORKOUT-18](./requirements/workout.md) |

표 칸에 담지 못한 설명은 다음과 같다. 항목 이름은 표의 용어와 같다.

- 운동 시간: 종료 확정 전에는 종료 시각을 보정할 수 있다.

## 코칭과 성장

| 용어 | 꾸기에서의 의미 | 기준 문서 |
| --- | --- | --- |
| 코칭 계획(Program) | 회원의 건강 목표와 신체 정보에 맞춰 만든 코칭 계획이다. 목표 칼로리와 영양 비율 등의 기준을 담는다. 특정 날짜에 적용되는 하루 목표와 구분한다. | [Coaching: REQ-COACH-01·03](./requirements/coaching.md) |
| 하루 목표(DailyGoal) | 특정 날짜에 적용되는 목표 칼로리다. Program의 기준을 따른다. Program이 조정돼도 지난 날짜의 목표는 바뀌지 않는다(Q-COACH-03). | [Coaching: REQ-COACH-03, Q-COACH-03](./requirements/coaching.md) |
| 남은 칼로리(Remaining Calories) | 목표 칼로리에서 섭취 칼로리를 뺀 값이다. 목표 칼로리 자체와 구분한다. 목표 칼로리에 평균 운동 소모가 들어가므로 그날 운동 소모는 더하지 않는다. | [Coaching: REQ-COACH-04·06](./requirements/coaching.md) |
| 체중 기록(Weight Record) | 측정 시점마다 남기는 몸무게 기록이다. 현재 회원 정보를 담는 프로필과 구분한다. 기록이 쌓이면 체중 추세를 계산하는 근거가 된다. | [Coaching: REQ-COACH-10](./requirements/coaching.md), [Member: REQ-MEMBER-08](./requirements/member.md) |
| 체중 추세(Weight Trend) | 여러 체중 기록으로 파악하는 변화 방향이다. 한 번 측정한 몸무게와 구분한다. 지난 14일 체중 기록의 기울기로 계산하며, 주간 재조정의 근거로 쓴다. 추세를 따로 보여 주는 화면은 보류다. | [Coaching: REQ-COACH-10·14, Q-COACH-07·08](./requirements/coaching.md) |
| 추정 소모 칼로리(Estimated Expenditure) | 기록한 섭취와 체중 변화로 추정한 회원의 실제 하루 소모 칼로리다. 공식으로 구한 하루 총 소비(TDEE)에서 출발해 매주 고친다. 평균 운동 소모를 포함한다. 운동 한 번의 소모 칼로리와 구분한다. | [Coaching: REQ-COACH-14](./requirements/coaching.md), [주간 재조정 기준](./design/weekly-target-adjustment.md) |
| 주간 재조정(Weekly Adjustment) | 매주 월요일 기록으로 추정 소모 칼로리를 고치고 목표 칼로리를 다시 맞추는 일이다. 회원이 고르는 다시 계산, 회원이 값을 정하는 직접 수정과 구분한다. | [Coaching: REQ-COACH-14·17](./requirements/coaching.md) |
| 스트릭(Streak) | 목표 달성이 연속으로 이어진 정도를 나타내는 공통 이름이다. 식단은 하루 목표를 기준으로 한 일 단위, 운동은 주간 운동 목표를 기준으로 한 주 단위의 별도 값이라서 서로 합산하지 않는다. 누적 기록 횟수와 구분한다. | [Growth: REQ-GROWTH-06·07·13](./requirements/growth.md), [Coaching: REQ-COACH-11·16](./requirements/coaching.md) |
| 식단 스트릭(Diet Streak) | 하루 목표를 달성한 날이 연속으로 이어진 일수다. 하루 목표 달성은 섭취 칼로리가 그날 하루 목표의 허용 범위 안에 드는 것이다. 끼니 수는 기준이 아니다. | [Growth: REQ-GROWTH-06·07](./requirements/growth.md), [Coaching: REQ-COACH-11](./requirements/coaching.md) |
| 운동 스트릭(Workout Streak) | 주간 운동 목표를 달성한 주가 연속으로 이어진 주수다. 최초 목표 설정 주는 인정 운동 1회로 달성한다. 운동 횟수 자체와 구분한다. | [Growth: REQ-GROWTH-07·13](./requirements/growth.md), [Coaching: REQ-COACH-16](./requirements/coaching.md) |
| 마일스톤(Milestone) | Streak이 정해진 구간에 도달한 사건이다. 그 결과로 받는 뱃지 자체와 구분한다. | [Growth: REQ-GROWTH-08](./requirements/growth.md) |
| 뱃지(Badge) | 마일스톤이나 PR 등의 조건을 충족했을 때 받는 표식이다. 계속 변하는 Streak 수치와 달리, 조건 달성의 결과로 획득한다. | [Growth: REQ-GROWTH-08·09](./requirements/growth.md) |

표 칸에 담지 못한 설명은 다음과 같다. 항목 이름은 표의 용어와 같다.

- 운동 스트릭: 목표를 채우면 즉시 주당 한 번 증가한다. 미달성 주는 주 마감에 끊긴다.

## 결제

| 용어 | 이 프로젝트에서의 의미 | 기준 문서 |
| --- | --- | --- |
| 이용권(Pass) | AI 루틴 추천을 한 번 더 받을 수 있는 권리다. 주간 무료 횟수를 다 쓴 뒤에 쓴다. 잔액은 Workout이 관리한다. | [Payment](./requirements/payment.md) |
| 결제 주문(Payment Order) | 회원이 이용권 상품을 사려고 만든 주문 하나다. 가격은 만들 때 정해지고 바뀌지 않는다. | [ADR-0038](./adr/0038-payment-order-state-and-reconciliation.md) |
| 승인(Confirm) | 회원이 결제창에서 인증한 결제를 서버가 결제사에 요청해 돈을 실제로 내게 하는 일이다. 인증만으로는 돈이 나가지 않는다. | 위와 같음 |
| 결제 원장(Payment Ledger) | 확정한 결제를 한 줄씩 추가만 하는 기록이다. 주문의 상태와 달리 고치지 않는다. | 위와 같음 |
| 대사(Reconciliation) | 결제사의 거래 목록과 결제 원장을 비교해 다른 것을 찾는 일이다. | 위와 같음 |

## 검수와 모델 운영

| 용어 | 꾸기에서의 의미 | 기준 문서 |
| --- | --- | --- |
| 검수(Review) | 관리자가 예측·수정 쌍을 확인하여 승인하거나 반려하는 과정이다. 회원이 음식 이름이나 양을 수정하는 동작과 구분한다. | [Admin: REQ-ADMIN-04·05](./requirements/admin-ml.md) |
| 수정률(Correction Rate) | 전체 예측·수정 쌍 중 회원이 고친 쌍의 비율이다. 실제 사용 과정에서의 수정 정도를 나타낸다. 평가 데이터로 측정하는 모델 정확도와 구분한다. | [Admin: REQ-ADMIN-08·18](./requirements/admin-ml.md) |
| 데이터셋 버전(Dataset Version) | 학습·평가에 사용하는 데이터 묶음을 구분하는 이름이다. 모델 버전과 별개의 이름이다. 어떤 데이터를 사용했는지 추적하는 기준이다. | [Admin: REQ-ADMIN-09·10](./requirements/admin-ml.md) |
| 모델 버전(Model Version) | 특정 학습 결과로 만들어진 모델을 구분하는 이름이다. 등록된 버전이 모두 회원의 사진 인식에 사용되는 것은 아니다. | [Admin: REQ-ADMIN-10·13·15·17](./requirements/admin-ml.md) |
| 오프라인 평가(Offline Evaluation) | 학습에 사용하지 않은 데이터로 새 모델과 현재 모델의 성능을 비교하는 과정이다. 여기서 오프라인은 회원 기기의 네트워크 연결 여부를 뜻하지 않는다. | [Admin: REQ-ADMIN-11](./requirements/admin-ml.md) |
| 품질 게이트(Quality Gate) | 평가 결과를 바탕으로 새 모델을 교체 후보로 받아들일지 판단하는 기준이다. 통과하더라도 실제 사진 인식에 적용하려면 별도의 사람 승인이 필요하다. | [Admin: REQ-ADMIN-12·13](./requirements/admin-ml.md) |
| 교체 후보(Replacement Candidate) | 품질 게이트를 통과해 사용 승인을 받을 수 있는 모델이다. 현재 회원의 사진 인식에 사용하는 모델과 구분한다. | [Admin: REQ-ADMIN-12·13·15](./requirements/admin-ml.md) |
| MLOps 1회전(MLOps Cycle) | 회원의 수정 데이터를 검수하고, 승인한 데이터로 학습·평가한 모델을 실제 인식에 적용하기까지의 흐름이다. 학습 한 번의 성공만으로 완료되는 것은 아니다. | [Admin: 범위, REQ-ADMIN-09·10·11·12·13·15](./requirements/admin-ml.md) |

## 협업에서 구분하는 개념

기술과 협업 용어 중 이 프로젝트에서 담당 범위를 혼동하기 쉬운 개념만 둔다.
라이브러리 사용법과 개발 규칙은 연결된 기준 문서에서 확인한다.

| 용어 | 이 프로젝트에서의 의미 | 기준 문서 |
| --- | --- | --- |
| 표면(Surface) | 폰(홈 화면 위젯 포함), 웹(랜딩 페이지·관리자), Spring, FastAPI·ml처럼 배포와 기술 기반을 구분하는 단위다. Member나 Meal 같은 제품 도메인과 구분한다. 워치는 2026-11-02에 폐기했다. | [ADR-0024](./adr/0024-context-manager-ownership.md), [ADR-0031](./adr/0031-drop-watch-app-for-widget.md) |
| 컨텍스트 관리자(Context Manager) | 한 컨텍스트의 기능을 폰·백엔드·마이그레이션까지 개발하고, 그 컨텍스트의 개념과 공개 이벤트·조회·API를 지키는 팀원이다. 다른 컨텍스트의 변경이 자기 컨텍스트에 영향을 줄 때 리뷰한다. 제품의 관리자(Admin 사용자)와 다르다. | [역할 분배](./roles.md), [ADR-0024](./adr/0024-context-manager-ownership.md) |
| 공통 경로 담당(Shared Path Owner) | `:core`, `global/`, `infra/`처럼 어느 컨텍스트에도 속하지 않는 공용 경로를 관리하는 팀원이다. 그 경로를 바꾸는 MR을 리뷰한다. | [역할 분배](./roles.md) |
| 트랙 담당(Track Owner) | Web, AI·ML처럼 컨텍스트가 아닌 표면이나 능력을 만드는 팀원이다. 각 컨텍스트의 기능을 붙일 때 그 컨텍스트 관리자의 리뷰를 받는다. | [역할 분배](./roles.md) |
| 꾸기(Kkugi) | 두 가지 뜻으로 쓴다. 제품 이름으로서의 꾸기는 이 서비스 전체(폰·홈 화면 위젯·웹·서버)를 가리킨다. 캐릭터로서의 꾸기는 홈에서 기록에 반응하는 마스코트(뻐꾸기)를 가리킨다. | [루트 README](../README.md), [공통: REQ-HOME-01](./requirements/common.md) |
| 홈 화면 위젯(Home Screen Widget) | 회원이 앱을 열지 않아도 볼 수 있게 폰 홈 화면에 두는 꾸기 위젯이다. 앱 안의 홈 화면과 구분한다. 보기와 앱 바로가기만 하며, 기록은 앱에서 한다. 잠금 화면 위젯과 알림은 홈 화면 위젯이 아니다. | [공통: REQ-HOME-07·Q-HOME-03](./requirements/common.md), [ADR-0031](./adr/0031-drop-watch-app-for-widget.md), [ADR-0032](./adr/0032-home-widget-in-feature-home.md) |

표 칸에 담지 못한 설명은 다음과 같다. 항목 이름은 표의 용어와 같다.

- 꾸기: 혼동될 수 있는 문장에서는 "꾸기 서비스"와 "꾸기 캐릭터"로 구분해 쓴다. 코드의 패키지 이름 `com.nyamnyam`과 일부 클래스 이름은 옛 이름 냠냠코치의 흔적이다. 별도 업무 항목에서 바꾼다.

## 이전 문서에 남아 있는 용어

아래 용어는 과거 문서를 읽기 위한 설명이다. 현행 구현 범위에 포함되지 않는다.

| 용어 | 과거에 뜻했던 개념 | 제외 근거 |
| --- | --- | --- |
| 경험치(XP, Experience Points) | 식사·운동·미션 등을 통해 쌓는 경험치였다. Streak이나 뱃지와는 별개의 성장 수치였다. 현행 제품에서는 제공하지 않는다. | [Growth: 폐기한 항목](./requirements/growth.md) |
| 레벨(Level) | 누적 XP의 구간을 표현하는 단계였다. 현행 Streak의 마일스톤과 구분한다. 현재는 제공하지 않는다. | [Growth: 폐기한 항목](./requirements/growth.md) |
| 외형 단계(Appearance Stage) | 레벨에 따라 꾸기 캐릭터의 모습을 바꾸는 단계였다. 캐릭터 자체를 홈에 보여주는 기능은 남아 있다. 이 변화 기능은 제외했다. | [Growth: REQ-GROWTH-01, 폐기한 항목](./requirements/growth.md) |
| 일일 미션(Daily Mission) | 매일 제시하는 과제를 완료하여 XP를 받는 기능이었다. 현행 하루 목표와 구분한다. 현재는 제공하지 않는다. | [Growth: 폐기한 항목](./requirements/growth.md) |
| 홈 담당(Home Owner) | 한 표면의 공통 기반을 관리하던 담당자였다. 그 표면의 모든 변경을 리뷰했다. 지금은 컨텍스트 관리자와 공통 경로 담당이 이 역할을 나누어 맡는다. | [ADR-0024](./adr/0024-context-manager-ownership.md) |
| 수직 소유(Vertical Ownership) | ADR-0012에서 A~F 한 사람이 도메인 하나의 폰·백엔드·마이그레이션을 맡던 방식이었다. 지금은 컨텍스트 관리자가 같은 범위를 맡는다. | [ADR-0024](./adr/0024-context-manager-ownership.md) |
| 타일(Tile) | 워치 홈에서 Streak과 칼로리를 보여주는 읽기 전용 카드였다. 워치 앱의 운동 기록 화면과 구분한다. 현행 범위에서는 제공하지 않는다. | [Growth: REQ-GROWTH-11](./requirements/growth.md) |
| 세션 소유권(Session Ownership) | 진행 중인 운동의 세트를 기록하거나 고칠 수 있는 기기를 구분하던 개념이었다. 한 기기에서 운동을 시작하면 다른 기기에서는 그 운동을 보기만 했다. 폰과 워치를 함께 쓰는 경우를 전제로 했다. | 폐기(2026-11-02). 워치 기능 폐기. [Workout: REQ-WORKOUT-10, 폐기한 항목](./requirements/workout.md), [ADR-0031](./adr/0031-drop-watch-app-for-widget.md) |
| 루틴 조정(Routine Adjustment) | 실제 운동 결과를 바탕으로 다음 운동일의 목표 무게나 볼륨을 바꾸는 일이었다. 끝난 운동 기록을 편집하는 동작과 구분했다. | 폐기(2026-11-02). MVP2 범위에서 제외. [Workout: REQ-WORKOUT-26·27, 폐기한 항목](./requirements/workout.md), [Coaching: REQ-COACH-07](./requirements/coaching.md) |
| 심박 요약(Heart Rate Summary) | 워치로 측정한 운동 세션의 평균·최대 심박을 담은 결과였다. 운동 중 심박 변화 전체를 저장하거나 폰에 실시간으로 보여주는 기능과 구분했다. | 폐기(2026-11-02). 워치 기능 폐기. [Workout: REQ-WORKOUT-16, 폐기한 항목](./requirements/workout.md), [ADR-0031](./adr/0031-drop-watch-app-for-widget.md) |
| 보조 앱(Companion) | 워치가 폰을 통해 루틴을 받고 기록을 서버에 전달하는 앱 방식이었다. 폰과 잠시 연결되지 않아도 운동할 수 있었다. 서버와 직접 통신하는 독립 앱을 뜻하지는 않았다. | 폐기(2026-11-02). 워치 앱 폐기. [ADR-0031](./adr/0031-drop-watch-app-for-widget.md), [ADR-0002](./adr/0002-watch-companion-offline-first.md) |
