# 시안 G 이관 현황과 남은 일

회원·홈·식사·운동·체중·성장의 생산 화면 연결을 G로 바꿨으며, 미지원 기능과 일부 기존 부품은 남겨 두었다.
테마 공존(B안)은 화면별 이관 과정이며, 최종 목표는 [ADR-0033](../docs/adr/0033-android-design-g-adoption.md)의 단일 G 테마다.
ADR-0033은 제안 상태이므로 팀 채택 기록은 확인 필요다.

이 문서는 S15P31E101-351에서 356까지의 통합 결과를 설명한다. 확인 기준은 2026-11-03의 통합 브랜치 생산 `src/main` 코드다.
시안 원본은 [`docs/ui/꾸기-화면-설계-G.html`](../docs/ui/꾸기-화면-설계-G.html)이다. 화면을 고칠 때는 지금 구현이 아니라 이 HTML과 비교한다. 지문은 [G 공통 기반](designsystem/G-DESIGN.md)에 있다.
2026-11-03 원본의 화면 ID 43개를 각각 한 번씩 집계했다. 2026-11-11에 시안이 바뀌었다(S15P31E101-639). 바뀐 화면과 새 화면은 7장에 있다.
상태는 코드의 이관 범위이며, 화면 캡처가 시안과 같다는 검증 결과는 아니다.

## 1. 화면별 현황

`이관`은 G 연결을 마친 화면이다. 현행 요구사항을 위한 배치·문구 차이는 남을 수 있다.
`일부 이관`은 시안 요소를 숨겼거나 기존 UI 부품을 남긴 화면이다.
`미이관`은 G 화면을 만들지 않은 항목이며, `제외`는 워치·폐기 범위다.
파일 경로는 저장소 루트 기준이다. G 파일이 없으면 차이 칸에 실제 처리 상태를 적었다.

담당 역할은 [역할 분배](../docs/roles.md)의 명칭을 쓴다.
홈은 [공통 요구사항](../docs/requirements/common.md#req-home-01)에 속한다.
역할 분배에는 home 모듈 소유가 명시되지 않아 홈 담당은 확인 필요로 남긴다.
앱 셸과 내비게이션 조립은 Android 공통이 담당한다.

| 화면 ID | 화면 이름 | G 화면 파일(저장소 루트 기준) | 상태 | 시안과 다른 점·숨긴 요소 | 담당 역할 |
| --- | --- | --- | --- | --- | --- |
| S1 | 로그인 | [android/feature/member/src/main/java/com/nyamnyam/feature/member/ui/login/GLoginScreen.kt](feature/member/src/main/java/com/nyamnyam/feature/member/ui/login/GLoginScreen.kt) | 이관 | 약관·최근 로그인·심사용 계정 진입을 유지한다. | Member 관리자 |
| S2 | 닉네임 | [android/feature/member/src/main/java/com/nyamnyam/feature/member/ui/onboarding/GOnboardingScreen.kt](feature/member/src/main/java/com/nyamnyam/feature/member/ui/onboarding/GOnboardingScreen.kt) | 이관 | 닉네임부터 진행한다. 기존 입력 검증을 유지한다. | Member 관리자 |
| S3 | 건강 목표 | [android/feature/member/src/main/java/com/nyamnyam/feature/member/ui/onboarding/GOnboardingScreen.kt](feature/member/src/main/java/com/nyamnyam/feature/member/ui/onboarding/GOnboardingScreen.kt) | 이관 | 실제 건강 목표 선택을 사용한다. | Member 관리자 |
| S4 | 신체 정보 | [android/feature/member/src/main/java/com/nyamnyam/feature/member/ui/onboarding/GOnboardingScreen.kt](feature/member/src/main/java/com/nyamnyam/feature/member/ui/onboarding/GOnboardingScreen.kt) | 이관 | 출생연도 대신 생년월일을 받는다. 활동량을 포함하며 입력 시트는 스크롤된다. | Member 관리자 |
| S5 | 꾸기와 첫 만남 | [android/feature/member/src/main/java/com/nyamnyam/feature/member/ui/onboarding/GOnboardingScreen.kt](feature/member/src/main/java/com/nyamnyam/feature/member/ui/onboarding/GOnboardingScreen.kt) | 일부 이관 | 예시 스트릭 숫자를 숨긴다. 서버 목표가 오기 전에는 계산 중으로 표시한다. | Member 관리자 |
| H1 | 홈 | [android/feature/home/src/main/java/com/nyamnyam/feature/home/ui/home/GHomeScreen.kt](feature/home/src/main/java/com/nyamnyam/feature/home/ui/home/GHomeScreen.kt) | 일부 이관 | 걷는 장면을 `HomeWalkingScene`의 Canvas로 그린다(생성 영상으로 교체 예정). 촬영은 탭바 가운데 버튼만 쓴다. 말풍선은 마지막 끼니 추천이 있으면 추천, 없으면 상황별 준비 문구다. 알림 아이콘은 H4 알림함을 열고, 안 읽은 알림이 있으면 점을 단다(S15P31E101-615). N일차는 홈 위에 H3 스트릭 시트를 띄운다(S15P31E101-602). | 확인 필요 |
| H2 | 홈 · 요약 펼침 | [android/feature/home/src/main/java/com/nyamnyam/feature/home/ui/home/GHomeScreen.kt](feature/home/src/main/java/com/nyamnyam/feature/home/ui/home/GHomeScreen.kt) | 일부 이관 | 끌어올리거나 머리줄을 눌러 펼친다. 뱃지 카드는 최근 7일 안에 받은 뱃지가 없으면 받은 개수를 보인다. 칼로리 기록 시각과 최근 운동일은 데이터가 없어 숨긴다. 지난주 리포트는 리포트가 있을 때만 보인다(S15P31E101-601). | 확인 필요 |
| H3 | 스트릭 시트 | [android/feature/home/src/main/java/com/nyamnyam/feature/home/ui/home/GHomeStreakSheet.kt](feature/home/src/main/java/com/nyamnyam/feature/home/ui/home/GHomeStreakSheet.kt) | 이관 | 상단 "N일차"로 연다. 다음 뱃지는 식단 스트릭 뱃지만 보이고, 남은 일수는 홈이 성장 조회 응답으로 센다. 지급 대기면 남은 일수를, 모두 받았으면 줄을 숨긴다. 요약 시트의 식단 카드는 스트릭 상세 화면으로 간다. | 확인 필요 |
| H4 | 알림 | [android/feature/home/src/main/java/com/nyamnyam/feature/home/ui/notification/NotificationInboxScreen.kt](feature/home/src/main/java/com/nyamnyam/feature/home/ui/notification/NotificationInboxScreen.kt) | 이관 | 홈 종 아이콘으로 연다. 알림함 API(`/api/v1/members/me/notifications`, S15P31E101-603)를 "오늘", "이번 주", "이전"으로 묶어 보이고, 누르면 읽음 처리 뒤 대상 화면으로 간다(S15P31E101-615). OS 권한 안내와는 별개다. | Member 관리자·Meal 관리자·Coaching 관리자 |
| M1 | 촬영 | [android/feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealphoto/GMealPhotoScreen.kt](feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealphoto/GMealPhotoScreen.kt) | 일부 이관 | 시스템 카메라·앨범을 사용한다. 내부 뷰파인더·플래시는 제공하지 않는다. 사진 보내기 단계를 유지한다. | Meal 관리자 |
| M2 | 인식 중 | [android/feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealphoto/GMealPhotoScreen.kt](feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealphoto/GMealPhotoScreen.kt) | 일부 이관 | 불확정 진행 표시를 쓴다. 계약에 없는 진행률·남은 시간을 숨긴다. | Meal 관리자 |
| M3 | 인식 결과 | [android/feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealphoto/GMealPhotoConfirmScreen.kt](feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealphoto/GMealPhotoConfirmScreen.kt) | 일부 이관 | 실제 g·영양을 표시한다. 일치율·탐지 상자·표준 인분을 숨긴다. 음식 바꾸기 버튼을 별도로 유지한다. | Meal 관리자 |
| M4 | 양 고치기 | [android/feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealphoto/GMealPhotoConfirmScreen.kt](feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealphoto/GMealPhotoConfirmScreen.kt) | 일부 이관 | 표준 인분 대신 g 편집 시트를 쓴다. 적용할 때만 초안에 반영한다. | Meal 관리자 |
| M5 | 다른 음식 찾기 | [android/feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/foodsearch/GFoodSearchScreen.kt](feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/foodsearch/GFoodSearchScreen.kt) | 일부 이관 | 표준 인분·공기·장 단위를 숨긴다. 계약의 100g 영양을 사용한다. | Meal 관리자 |
| M6 | 인식 실패 | [android/feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealphoto/GMealPhotoScreen.kt](feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealphoto/GMealPhotoScreen.kt) | 이관 | 검색과 다른 사진 선택을 제공한다. 다른 사진 선택은 촬영 진입으로 돌아간다. | Meal 관리자 |
| M7 | 식사 목록 | [android/feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealhome/GMealHomeScreen.kt](feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealhome/GMealHomeScreen.kt) | 일부 이관 | 사진 없는 요약은 음식 아이콘이다. 영양소별 목표·과거 목표 비율을 숨긴다. 날짜 줄은 가로 스크롤된다. | Meal 관리자 |
| M8 | 식사 상세 | [android/feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealdetail/GMealDetailScreen.kt](feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealdetail/GMealDetailScreen.kt) | 일부 이관 | 표준 인분을 숨긴다. 원본 인식 후보와 저장 항목을 별도로 표시한다. 당일 변경 제한을 유지한다. | Meal 관리자 |
| M9 | 연결 없이 촬영 | 없음 | 제외 | 오프라인 사진 보관은 만들지 않는다. 현행 오프라인 촬영·저장 차단을 따른다. | Meal 관리자 |
| W1, W14 | 운동 탭, 루틴이 없는 처음 | [android/feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/workouthome/WorkoutHomeScreen.kt](feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/workouthome/WorkoutHomeScreen.kt) | 일부 이관 | 시안 배치로 다시 만들었다(S15P31E101-641). 예정 시각은 데이터가 없어 숨기고, 그 자리를 날짜별 일정 링크로 쓴다. "루틴 N개"는 루틴 목록, 이번 주 타일은 날짜별 일정을 연다. 화면 설계 2(W1′-1·W1′-2)에 맞춰 "운동 시작"은 루틴으로 시작할지 루틴 없이 시작할지 고르는 운동 시작 화면(`ui/workoutstart`)을 연다. 진행 중 카드는 시작 시각, 경과 분, 끝낸 세트와 "돌아가기"만 두고 끝내기·취소는 운동 화면 안에서 한다. "02 이번 주" 링크는 "내 루틴 전체 보기"다. 목표 칩은 시안의 2~5회에 1~7회 목표 시트를 여는 "다른 횟수" 칩을 더했다(REQ-COACH-16). `.fchip`·`.pillbtn`·`.tile`은 화면 안에서 그린다. 남은 토큰화 작업: 시안 색 `#3F5368`(타일 글자)·`#C2476A`(스트릭 글자)·`#DDE3EA`(칩·단추 테두리)·`#CFD8E3`(점선 타일 테두리)을 `WorkoutHomeScreen.kt`에 직접 두었다. 식사 화면에도 같은 값이 있어 `KkugiGColorTokens`로 올리는 후속이 필요하다(S15P31E101-641 리뷰 F5). | Workout 관리자 |
| W2 | AI 루틴 추천 | [android/feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/routinerecommend/GRoutineRecommendScreen.kt](feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/routinerecommend/GRoutineRecommendScreen.kt) | 일부 이관 | 규칙 추천(REQ-WORKOUT-32) 화면을 W2 모양으로 바꿨다(S15P31E101-645). 추천에 세트·횟수가 없어 종목 아래에는 부위를 적고 예상 시간 칩은 없다. 루틴이 여럿이면 고르기·펼치기·바꾸기·빼기를 유지한다. 규칙 추천은 다시 받아도 결과가 같아 "다시 추천"을 두지 않고 저장 버튼 하나만 둔다. AI 추천과 재추천 연결은 S15P31E101-575가 맡는다. | Workout 관리자 |
| W3 | 루틴 편집 | [android/feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/routineeditor/RoutineEditorScreen.kt](feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/routineeditor/RoutineEditorScreen.kt) | 일부 이관 | 반복 요일과 루틴 단위 휴식 행은 숨긴다(S15P31E101-646). 운동 일정·최근 기록 불러오기·예상 시간 행을 둔다. 종목을 누르면 같은 화면이 종목 상세로 바뀌고, 휴식과 세트 목표는 휠 대신 숫자 입력칸으로 고친다(S15P31E101-645). | Workout 관리자 |
| W4 | 운동 찾기 | [android/feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/exercisesearch/ExerciseSearchScreen.kt](feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/exercisesearch/ExerciseSearchScreen.kt) | 일부 이관 | 루틴 편집은 복수 선택과 "N개 추가"를 쓴다(S15P31E101-645). 세션의 종목 추가와 추천의 운동 바꾸기는 단일 선택이다. 시작 자세 그림과 유산소 칩을 유지한다. 줄 아래에는 시안의 영어 이름·기록 방식 사이에 부위와 장비를 넣는다("Bench Press · 가슴 · 바벨 · 무게 · 횟수"). 확정 요구사항 REQ-WORKOUT-04(이름·부위·장비)가 시안보다 앞서기 때문이다. 기존 로딩 부품이 남았다. | Workout 관리자 |
| W5 | 세트 기록 | [android/feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/workoutsession/WorkoutSessionScreen.kt](feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/workoutsession/WorkoutSessionScreen.kt) | 일부 이관 | 종목 하나씩 보이고 지금 세트만 휠 카드로 펼친다(S15P31E101-642). W11·W16·W13·W12도 같은 화면이다. 화면 설계 2(W5′-1·W5′-2·W5′b·W5′-4·W28·W30·W31·W32)에 맞춰 머리줄은 접기·"운동 N분째"·"끝내기"이고, 종목 목록 시트에서 건너뛰기·종목 추가·운동 취소를 한다. 끝낸 세트는 줄을 눌러 고치고, 끝내기는 운동 전체 확인 화면과 끝난 시각 시트를 거친다. 종목 순서 옮기기는 화면에서 뺐다. | Workout 관리자 |
| W6 | 휴식 | [android/feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/workoutsession/WorkoutSessionRest.kt](feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/workoutsession/WorkoutSessionRest.kt) | 이관 | 휴식 중에는 세트 화면 대신 전체 화면으로 보인다. +30초 하나(D37, 화면 설계 2 W6′-1), 방금 끝낸 세트의 완료 취소, 다음 세트 카드를 둔다. 화면을 떠나 있던 사이 휴식이 끝났으면 끝난 시각과 "N세트 하러 가기"를 보인다(W6′-2). 권한 안내는 기존 문구를 유지한다. | Workout 관리자 |
| W7 | 워치로 운동 중 | 없음 | 제외 | 워치와 폰·워치 연동은 폐기했다. | Workout 관리자 |
| W8 | 운동 완료 | [android/feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/workoutfinish/WorkoutFinishScreen.kt](feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/workoutfinish/WorkoutFinishScreen.kt) | 일부 이관 | 소모 kcal(Q-WORKOUT-12 미정)과 다음 무게 제안 문구(REQ-COACH-07 폐기)를 숨긴다. 시안에 없는 전송 상태와 "루틴에 반영하기"를 유지한다(S15P31E101-644). "기록 보기"로 이번 기록 상세를 연다(화면 설계 2 W8′-1). | Workout 관리자 |
| W9 | 운동 기록 | [android/feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/recorddetail/WorkoutRecordDetailScreen.kt](feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/recorddetail/WorkoutRecordDetailScreen.kt) | 일부 이관 | 소모 kcal을 숨긴다. 시작 당시 계획 보기와 종목별 최고 기록 시트를 유지한다. 한 줄 요약과 상태 알약은 큰 글씨에서 이름을 밀지 않게 이름 아래 줄에 둔다(S15P31E101-644). | Workout 관리자 |
| W10·W15 | 운동 기록 목록·기록 없음 | [android/feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/recordlist/WorkoutRecordListScreen.kt](feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/recordlist/WorkoutRecordListScreen.kt) | 이관 | 새 기록 배지에 PR 종목 이름을 함께 적는다("새 기록 · 벤치프레스"). 시안은 "새 기록"만 그리지만 REQ-WORKOUT-28이 PR 종목을 보이게 하므로 요구사항을 따른다. 주 머리의 체크는 서버 판정만 따르고, 목표는 판정 이력이 있는 최근 약 5주에만 붙는다. 읽은 범위에 기록이 없고 더 앞을 읽을 수 있으면 W15 대신 "이 기간에는 운동 기록이 없어요"와 더 보기를 둔다(S15P31E101-644). | Workout 관리자 |
| C1 | 주간 리포트 | 없음 | 미이관 | 리포트 API가 없다. 코칭 홈 골격은 별도 표에 기재한다. | Coaching 관리자 |
| C2 | 체중 | [android/feature/coaching/src/main/java/com/nyamnyam/feature/coaching/ui/weightrecord/GWeightRecordScreen.kt](feature/coaching/src/main/java/com/nyamnyam/feature/coaching/ui/weightrecord/GWeightRecordScreen.kt) | 일부 이관 | 오늘 입력과 기간별(1개월·3개월·6개월·1년) 체중 변화 그래프를 표시한다. 지난 기록의 값은 그래프를 눌렀을 때만 보인다(S15P31E101-604). 기간 변화량·Health Connect를 숨긴다. | Coaching 관리자 |
| C3 | 저녁 추천 | 없음 | 미이관 | 저녁 추천 API가 없다. 진입도 숨긴다. | Coaching 관리자 |
| C4 | 영양 채팅 | NutritionChatRoute | 연결 | 마이에서 꾸기에게 묻기로 진입한다. Spring 검증 SSE와 현재 화면 메모리 보존을 사용한다. | Coaching 관리자 |
| G1 | 뱃지 획득 | [android/feature/growth/src/main/java/com/nyamnyam/feature/growth/ui/growthhome/BadgeEarnedSheet.kt](feature/growth/src/main/java/com/nyamnyam/feature/growth/ui/growthhome/BadgeEarnedSheet.kt) | 이관 | GSheet와 시안의 꾸기 캐릭터를 쓰고 GrowthHomeRoute가 GTheme 안에서 띄운다. 받은 날짜를 남기고 주 버튼 문구는 "확인"을 유지한다. 시안의 "좋아요"를 따르지 않는다(S15P31E101-463). | Growth 관리자 |
| G2 | 뱃지 모음 | [android/feature/growth/src/main/java/com/nyamnyam/feature/growth/ui/badges/GBadgeCollectionScreen.kt](feature/growth/src/main/java/com/nyamnyam/feature/growth/ui/badges/GBadgeCollectionScreen.kt) | 일부 이관 | 서버 이름·단계·획득일을 네 칸 격자로 표시한다. 메달은 식단 파란 불꽃, 운동 분홍 불꽃, 그 밖은 트로피이고 잠긴 것은 회색 자물쇠다(S15P31E101-469). 단계 값은 Q-GROWTH-14가 정한 식단 3·7·30·100일과 운동 1·4·12·26주를 쓰므로 시안의 운동 4·8·12·24주와 다르다. PR 분류와 서버가 주지 않은 예시 뱃지는 숨긴다. | Growth 관리자 |
| Y1 | 마이 | [android/feature/member/src/main/java/com/nyamnyam/feature/member/ui/my/GMyScreen.kt](feature/member/src/main/java/com/nyamnyam/feature/member/ui/my/GMyScreen.kt) | 일부 이관 | 머리 카드, 하루 목표·체중 타일, 목표·신체 정보 카드, 꾸기에게 묻기 카드, 뱃지 선반 순서로 둔다(S15P31E101-624). 카드마다 목적지가 하나다. 머리 카드는 그림·닉네임 수정, 타일은 Coaching의 목표 칼로리와 체중 화면, 목표·신체 정보 카드는 건강 목표·신체 정보 수정으로 간다. 뱃지 선반은 Growth 것이고 `:app`이 꽂는다. 주간 리포트·Health Connect·워치 연결 행을 숨긴다. | Member 관리자 |
| Y2 | 프로필 고치기 | [android/feature/member/src/main/java/com/nyamnyam/feature/member/ui/profile/GProfileScreen.kt](feature/member/src/main/java/com/nyamnyam/feature/member/ui/profile/GProfileScreen.kt) | 이관 | 한 화면에 한 구역만 보인다(S15P31E101-624). 그림·닉네임 구역과 건강 목표·신체 정보 구역이고, 마이의 입구마다 하나씩 대응한다. 저장은 구역과 상관없이 프로필 전체를 보낸다. 아바타·성별·생년월일·활동량 편집을 보존한다. 현재 체중 조회와 체중 기록 진입을 제공한다. | Member 관리자 |
| Y3 | 목표 다시 계산 | 없음 | 미이관 | 재계산 선택 시트는 아직 없다. 기존 선택 API 연결과 새 목표 미리보기 계약을 구별해야 한다. | Coaching 관리자·확인 필요(홈 연결) |
| Y4 | 탈퇴 | [android/feature/member/src/main/java/com/nyamnyam/feature/member/ui/withdrawal/GWithdrawalScreen.kt](feature/member/src/main/java/com/nyamnyam/feature/member/ui/withdrawal/GWithdrawalScreen.kt) | 이관 | 현행 보관 안내와 별도 탈퇴 재확인을 유지한다. | Member 관리자 |
| E1 | 오프라인 홈 | [android/feature/home/src/main/java/com/nyamnyam/feature/home/ui/home/GHomeScreen.kt](feature/home/src/main/java/com/nyamnyam/feature/home/ui/home/GHomeScreen.kt) | 이관 | `GOfflineBanner`에 실제 마지막 조회 시각만 쓴다. 장면을 멈추고 잠든 꾸기를 보이며 말풍선을 숨긴다. 오프라인 촬영 차단을 유지한다. | 확인 필요 |
| E2 | 일반 오류 | [android/feature/home/src/main/java/com/nyamnyam/feature/home/ui/home/GHomeScreen.kt](feature/home/src/main/java/com/nyamnyam/feature/home/ui/home/GHomeScreen.kt) | 이관 | 오류 화면은 스크롤되고 버튼은 아래에 둔다. 홈으로는 오류를 닫고 다시 조회한다. | 확인 필요 |
| R1 | 루틴 고르기 | 없음 | 제외 | 워치 화면은 ADR-0031에 따라 제공하지 않는다. | Workout 관리자 |
| R2 | 세트 | 없음 | 제외 | 워치 화면은 ADR-0031에 따라 제공하지 않는다. | Workout 관리자 |
| R3 | 휴식 | 없음 | 제외 | 워치 화면은 ADR-0031에 따라 제공하지 않는다. | Workout 관리자 |
| R4 | 운동 끝 | 없음 | 제외 | 워치 화면은 ADR-0031에 따라 제공하지 않는다. | Workout 관리자 |

43개 중 이관 9개, 일부 이관 21개, 미이관 7개, 제외 6개다.

M2·M6은 GMealPhotoScreen의 상태 분기다. M4는 GMealPhotoConfirmScreen 안의 편집 시트다.
G1의 실제 파일은 [android/feature/growth/src/main/java/com/nyamnyam/feature/growth/ui/growthhome/BadgeEarnedSheet.kt](feature/growth/src/main/java/com/nyamnyam/feature/growth/ui/growthhome/BadgeEarnedSheet.kt)이다.
S15P31E101-301의 확인·재표시 정책을 유지한 상태로 외형을 G로 옮겨야 한다.

### 시안에 없는 생산 화면

다음 항목은 43개 집계에 넣지 않았다. 기존 사용 흐름은 유지한다.

| 생산 화면 | G 화면 또는 연결 파일(저장소 루트 기준) | 상태 | 남은 차이·정리 | 담당 역할 |
| --- | --- | --- | --- | --- |
| MealEntry | [android/feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealentry/GMealEntryScreen.kt](feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealentry/GMealEntryScreen.kt) | 이관 | 직접 기록과 기존 저장 차단을 유지한다. | Meal 관리자 |
| MealEdit | [android/feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealedit/GMealEditScreen.kt](feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealedit/GMealEditScreen.kt) | 이관 | 기존 수정 제한을 유지한다. | Meal 관리자 |
| MealSaved | [android/feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealentry/GMealSavedScreen.kt](feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealentry/GMealSavedScreen.kt) | 이관 | 저장 완료와 확인 후 복귀를 유지한다. | Meal 관리자 |
| RoutineList | [android/feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/routinelist/GRoutineListScreen.kt](feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/routinelist/GRoutineListScreen.kt) | 일부 이관 | 주간 목표 편집 시트와 하단 컨테이너는 기존 부품이다. | Workout 관리자 |
| WorkoutSchedule | [android/feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/schedule/GWorkoutScheduleScreen.kt](feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/schedule/GWorkoutScheduleScreen.kt) | 일부 이관 | 날짜 예약·이동·삭제를 유지한다. 기존 시트와 상태 부품을 재사용한다. | Workout 관리자 |
| WorkoutRecordList | [android/feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/recordlist/GWorkoutRecordListScreen.kt](feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/recordlist/GWorkoutRecordListScreen.kt) | 일부 이관 | 기존 아이콘 버튼·배너·로딩 부품과 전송 상태 표시가 남았다. | Workout 관리자 |
| Start | [android/feature/member/src/main/java/com/nyamnyam/feature/member/ui/start/StartRoute.kt](feature/member/src/main/java/com/nyamnyam/feature/member/ui/start/StartRoute.kt) | 이관 | 같은 파일의 StartScreen이 G 배경을 그린다. 별도 G Screen 파일은 없다. | Member 관리자 |
| 알림 권한 안내 | [android/feature/member/src/main/java/com/nyamnyam/feature/member/ui/notification/NotificationPermissionPromptRoute.kt](feature/member/src/main/java/com/nyamnyam/feature/member/ui/notification/NotificationPermissionPromptRoute.kt) | 이관 | GTheme 안의 AlertDialog와 G 버튼을 쓴다. H4 알림함과 별개다. | Member 관리자 |
| 코칭 홈 | [android/feature/coaching/src/main/java/com/nyamnyam/feature/coaching/ui/coachinghome/GCoachingHomeScreen.kt](feature/coaching/src/main/java/com/nyamnyam/feature/coaching/ui/coachinghome/GCoachingHomeScreen.kt) | 이관 | 로딩·빈 상태 골격이다. C1·C3·C4 기능은 없다. | Coaching 관리자 |
| 성장 길 | [android/feature/growth/src/main/java/com/nyamnyam/feature/growth/ui/growthhome/GGrowthHomeScreen.kt](feature/growth/src/main/java/com/nyamnyam/feature/growth/ui/growthhome/GGrowthHomeScreen.kt) | 일부 이관 | 기존 길 블록·캐릭터 재생·판정 상세 부품을 재사용한다. | Growth 관리자 |

앱 셸은 홈·식사·운동·마이 네 탭과 중앙 촬영 행동이다.
성장 탭은 없앴지만 성장 길·스트릭·뱃지 목적지는 유지한다.
연결 근거는 [android/app/src/main/java/com/nyamnyam/NyamNavHost.kt](app/src/main/java/com/nyamnyam/NyamNavHost.kt)와 [android/designsystem/src/main/java/com/nyamnyam/designsystem/g/GBottomBar.kt](designsystem/src/main/java/com/nyamnyam/designsystem/g/GBottomBar.kt)이다.

## 2. 화면을 고칠 때 지킬 것

1. G 공통 부품과 토큰을 먼저 사용한다.
   [G 규격](designsystem/G-DESIGN.md)은 색·글꼴·간격·버튼·상태 표시를 정한다.
   Route는 화면 연결 함수이며, 이 경계에서 GTheme을 적용한다.
2. 부족한 공통 부품은 `android/designsystem/src/main/java/com/nyamnyam/designsystem/g/`에 추가한다.
   [designsystem 규칙](designsystem/AGENTS.md#5-영역-규칙)에 따라 카탈로그 예시를 추가하고 Android 공통 리뷰를 받는다.
   [ADR-0018](../docs/adr/0018-phone-designsystem-module.md)은 공통 UI와 feature의 경계를 정한다.
3. 계약에 없는 값을 예시로 채우지 않는다.
   [ADR-0033](../docs/adr/0033-android-design-g-adoption.md)은 미지원 값과 후속 화면의 노출을 금지한다.
   계약 변경은 [Android 규칙](AGENTS.md#3-엄격-트리거)에 따라 합의와 엄격 절차를 거친다.
4. 시안과 현행 요구사항이 다르면 현행 요구사항을 적용한다.
   [회원 요구사항](../docs/requirements/member.md)은 출생연도 대신 생년월일을 받는다.
   [성장 요구사항](../docs/requirements/growth.md)은 운동 마일스톤을 1·4·12·26주로 정한다.
   시안의 숫자를 저장·판정 정책으로 복사하지 않는다.
5. 접근성을 화면 단위로 확인한다.
   [G 접근성 규격](designsystem/G-DESIGN.md#생산-상태와-접근성)은 48dp 조작 영역, 360dp 폭, fontScale 1.3을 요구한다.
   스크롤로 마지막 행동에 접근해야 한다. 아이콘 버튼에는 동작 설명을 제공한다.
   실제 기기에서 큰 글씨와 TalkBack을 확인한다.

## 3. 공통 부품 요청

플랜의 요청 9건에서 입력칸 중복을 합치면 7종이다.
`GTextField`의 비활성·표시 형식·라벨 숨김 지원은 `d618ce4f`에서 반영했다.
`GMealField`, `GMemberField`, `GWorkoutTextField`는 현재 GTextField를 감싸는 함수다.
따라서 별도 입력 외형을 다시 만들 필요가 없다.

| 요청 | 요청한 모듈 | 현재 모듈 안 대안(파일 경로) | 처리 상태 |
| --- | --- | --- | --- |
| G 입력의 enabled·표시 형식·오류·라벨 처리 | member·meal·workout | [android/feature/member/src/main/java/com/nyamnyam/feature/member/ui/g/GMemberComponents.kt](feature/member/src/main/java/com/nyamnyam/feature/member/ui/g/GMemberComponents.kt)의 GMemberField; [android/feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/GMealParts.kt](feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/GMealParts.kt)의 GMealField; [android/feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/g/GWorkoutComponents.kt](feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/g/GWorkoutComponents.kt)의 GWorkoutTextField | 반영. d618ce4f의 공통 입력을 사용한다. 오류 설명은 모듈 문구로 전달한다. |
| 값 요약·오류와 스크롤 편집 시트 | member | [android/feature/member/src/main/java/com/nyamnyam/feature/member/ui/g/GMemberComponents.kt](feature/member/src/main/java/com/nyamnyam/feature/member/ui/g/GMemberComponents.kt)의 GMemberEditableRow | 후속. 모듈 패턴을 공통화할지 Android 공통과 결정한다. |
| 불확정 진행 상태 | meal | [android/feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/GMealParts.kt](feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/GMealParts.kt)의 GMealLoading | GLoadingState가 이미 있다. 같은 메시지와 상태 의미를 유지하며 교체할 수 있다. |
| 증감·직접 입력·범위가 있는 수량 조절 | workout | [android/feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/g/GWorkoutComponents.kt](feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/g/GWorkoutComponents.kt)의 GWorkoutQuantityPicker | 부분 반영. 공통 휠 `GWheelPicker`를 더했다(S15P31E101-640). 화면 교체는 운동 화면 작업에서 한다. |
| 제목·설명·보조 행동 목록 줄 | workout | [android/feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/g/GWorkoutComponents.kt](feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/g/GWorkoutComponents.kt)의 GWorkoutListItem | 후속. 큰 글씨에서 보조 행동을 별도 줄로 배치한다. |
| 달성·미달성·기록 없음·판정 전·예정 날짜 표시 | growth | [android/feature/growth/src/main/java/com/nyamnyam/feature/growth/ui/streakdetail/GStreakDetailScreen.kt](feature/growth/src/main/java/com/nyamnyam/feature/growth/ui/streakdetail/GStreakDetailScreen.kt)의 주간 날짜 표시 | 후속. GStreakDays가 상태를 구별하도록 확장할지 합의한다. |
| G 체중 조절기 | coaching | [android/feature/coaching/src/main/java/com/nyamnyam/feature/coaching/ui/weightrecord/GWeightRecordScreen.kt](feature/coaching/src/main/java/com/nyamnyam/feature/coaching/ui/weightrecord/GWeightRecordScreen.kt)의 조절기(−/+ 버튼과 숫자 자리 편집)와 WeightRecordActions | 후속. 값 범위·저장·오류 콜백을 보존해 공통화한다. |

### 이미 있는 상태 부품의 적용 후보

[android/designsystem/src/main/java/com/nyamnyam/designsystem/g/GStates.kt](designsystem/src/main/java/com/nyamnyam/designsystem/g/GStates.kt)에는 GLoadingState·GErrorState·GEmptyState·GOfflineBanner가 있다.
아래는 추가 요청 수에 포함하지 않은 교체 후보다.

| 현재 위치·임시 표시 | 교체 후보 | 보존할 조건 |
| --- | --- | --- |
| [android/feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/GMealParts.kt](feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/GMealParts.kt)의 GMealLoading | GLoadingState | 실제 진행률을 새로 만들지 않는다. |
| [android/feature/coaching/src/main/java/com/nyamnyam/feature/coaching/ui/coachinghome/GCoachingHomeScreen.kt](feature/coaching/src/main/java/com/nyamnyam/feature/coaching/ui/coachinghome/GCoachingHomeScreen.kt)의 인라인 로딩·빈 상태 | GLoadingState·GEmptyState | 미지원 코칭 기능을 완성된 것으로 표시하지 않는다. |
| [android/feature/coaching/src/main/java/com/nyamnyam/feature/coaching/ui/weightrecord/GWeightRecordScreen.kt](feature/coaching/src/main/java/com/nyamnyam/feature/coaching/ui/weightrecord/GWeightRecordScreen.kt)의 빈 그래프 안내 | GEmptyState | 조회 실패는 GErrorState로 바꿨다(S15P31E101-604). 기록이 없는 기간과 기록이 아예 없는 회원을 구별한다. |
| [android/feature/growth/src/main/java/com/nyamnyam/feature/growth/ui/badges/GBadgeCollectionScreen.kt](feature/growth/src/main/java/com/nyamnyam/feature/growth/ui/badges/GBadgeCollectionScreen.kt)의 로딩·오류·빈 목록 | GLoadingState·GErrorState·GEmptyState | 서버 이름과 재시도를 유지한다. |
| [android/feature/home/src/main/java/com/nyamnyam/feature/home/ui/home/GHomeScreen.kt](feature/home/src/main/java/com/nyamnyam/feature/home/ui/home/GHomeScreen.kt)의 GHomeError | GErrorState | 홈 복귀와 아래 버튼 배치를 유지한다. 오프라인 안내는 S15P31E101-601에서 GOfflineBanner로 바꿨다. |

## 4. 기존 코드 정리 안내(U8)

기존 Screen은 파일 이름만 보고 삭제하면 안 된다.
새 G 화면이 기존 파일의 콜백 타입과 표시 함수를 사용하기 때문이다.
표는 생산 `src/main`의 G 접두사가 없는 `*Screen.kt` 27개를 포함한다.
기존 `GrowthHomeScreen.kt`도 포함하므로 정리 후보는 총 28개다.
GrowthHomeScreen은 이름이 G로 시작하지만 새 GGrowthHomeScreen과 구별해야 한다.
StartScreen은 StartRoute.kt 안에 있으며 현재 G 배경을 사용하므로 이 목록의 삭제 대상이 아니다.

‘직접 호출 없음’은 생산 Route에서 기존 최상위 화면 함수를 부르지 않는다는 뜻이다.
도달할 수 없는 private 함수 안의 호출은 별도로 표시했다.
테스트 칸의 ‘공유 타입’은 기존 화면 대신 그 파일의 Actions를 쓰는 G 화면 검사다.
‘없음’은 직접 참조 테스트를 찾지 못했다는 뜻이다.

| 기존 Screen 파일 | 생산 Route의 호출 | 새 G 화면의 재사용·삭제 전 옮길 이름 | 직접 참조하는 테스트 파일 |
| --- | --- | --- | --- |
| [android/feature/coaching/src/main/java/com/nyamnyam/feature/coaching/ui/coachinghome/CoachingHomeScreen.kt](feature/coaching/src/main/java/com/nyamnyam/feature/coaching/ui/coachinghome/CoachingHomeScreen.kt) | 직접 호출 없음 | 없음 | 없음 |
| [android/feature/coaching/src/main/java/com/nyamnyam/feature/coaching/ui/weightrecord/WeightRecordScreen.kt](feature/coaching/src/main/java/com/nyamnyam/feature/coaching/ui/weightrecord/WeightRecordScreen.kt) | 직접 호출 없음 | WeightRecordActions | [GWeightRecordScreenTest.kt](feature/coaching/src/test/java/com/nyamnyam/feature/coaching/ui/weightrecord/GWeightRecordScreenTest.kt) (공유 타입) |
| [android/feature/growth/src/main/java/com/nyamnyam/feature/growth/ui/badges/BadgeCollectionScreen.kt](feature/growth/src/main/java/com/nyamnyam/feature/growth/ui/badges/BadgeCollectionScreen.kt) | 직접 호출 없음 | 없음 | [BadgeCollectionScreenTest.kt](feature/growth/src/test/java/com/nyamnyam/feature/growth/ui/badges/BadgeCollectionScreenTest.kt) |
| [android/feature/growth/src/main/java/com/nyamnyam/feature/growth/ui/growthhome/GrowthHomeScreen.kt](feature/growth/src/main/java/com/nyamnyam/feature/growth/ui/growthhome/GrowthHomeScreen.kt) | 직접 호출 없음 | 파일 안 함수 재사용은 없다. BadgeEarnedSheet는 별도 파일이며 Route에서 계속 호출한다. | [BadgeEarnedSheetTest.kt](feature/growth/src/test/java/com/nyamnyam/feature/growth/ui/growthhome/BadgeEarnedSheetTest.kt)<br>[GrowthHomeScreenTest.kt](feature/growth/src/test/java/com/nyamnyam/feature/growth/ui/growthhome/GrowthHomeScreenTest.kt) |
| [android/feature/growth/src/main/java/com/nyamnyam/feature/growth/ui/streakdetail/StreakDetailScreen.kt](feature/growth/src/main/java/com/nyamnyam/feature/growth/ui/streakdetail/StreakDetailScreen.kt) | 직접 호출 없음 | 없음 | 없음 |
| [android/feature/home/src/main/java/com/nyamnyam/feature/home/ui/home/HomeScreen.kt](feature/home/src/main/java/com/nyamnyam/feature/home/ui/home/HomeScreen.kt) | 직접 호출 없음 | HomeActions | [GHomeScreenTest.kt](feature/home/src/test/java/com/nyamnyam/feature/home/ui/home/GHomeScreenTest.kt) (공유 타입)<br>[HomeScreenTest.kt](feature/home/src/test/java/com/nyamnyam/feature/home/ui/home/HomeScreenTest.kt) |
| [android/feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/foodsearch/FoodSearchScreen.kt](feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/foodsearch/FoodSearchScreen.kt) | 직접 호출 없음; MealPhotoRoute의 미사용 MealPhotoConfirmContent 안에만 호출이 남았다. | FoodSearchActions | [GMealScreensTest.kt](feature/meal/src/test/java/com/nyamnyam/feature/meal/ui/GMealScreensTest.kt) (공유 타입)<br>[FoodSearchScreenTest.kt](feature/meal/src/test/java/com/nyamnyam/feature/meal/ui/foodsearch/FoodSearchScreenTest.kt) |
| [android/feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealdetail/MealDetailScreen.kt](feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealdetail/MealDetailScreen.kt) | 직접 호출 없음 | MealDetailActions | [GMealScreensTest.kt](feature/meal/src/test/java/com/nyamnyam/feature/meal/ui/GMealScreensTest.kt) (공유 타입)<br>[MealDetailScreenTest.kt](feature/meal/src/test/java/com/nyamnyam/feature/meal/ui/mealdetail/MealDetailScreenTest.kt) |
| [android/feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealedit/MealEditScreen.kt](feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealedit/MealEditScreen.kt) | 직접 호출 없음 | MealEditActions | [MealEditScreenTest.kt](feature/meal/src/test/java/com/nyamnyam/feature/meal/ui/mealedit/MealEditScreenTest.kt) |
| [android/feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealentry/MealEntryScreen.kt](feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealentry/MealEntryScreen.kt) | 직접 호출 없음 | MealEntryActions | [MealEntryScreenTest.kt](feature/meal/src/test/java/com/nyamnyam/feature/meal/ui/mealentry/MealEntryScreenTest.kt) |
| [android/feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealentry/MealSavedScreen.kt](feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealentry/MealSavedScreen.kt) | 직접 호출 없음; MealPhotoRoute의 미사용 MealPhotoConfirmContent 안에만 호출이 남았다. | 없음 | [MealSavedScreenTest.kt](feature/meal/src/test/java/com/nyamnyam/feature/meal/ui/mealentry/MealSavedScreenTest.kt) |
| [android/feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealhome/MealHomeScreen.kt](feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealhome/MealHomeScreen.kt) | 직접 호출 없음 | MealHomeActions | [GMealScreensTest.kt](feature/meal/src/test/java/com/nyamnyam/feature/meal/ui/GMealScreensTest.kt) (공유 타입)<br>[MealHomeScreenTest.kt](feature/meal/src/test/java/com/nyamnyam/feature/meal/ui/mealhome/MealHomeScreenTest.kt) |
| [android/feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealphoto/MealPhotoConfirmScreen.kt](feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealphoto/MealPhotoConfirmScreen.kt) | 직접 호출 없음; MealPhotoRoute의 미사용 MealPhotoConfirmContent 안에만 호출이 남았다. | MealPhotoConfirmActions | [GMealScreensTest.kt](feature/meal/src/test/java/com/nyamnyam/feature/meal/ui/GMealScreensTest.kt) (공유 타입)<br>[MealPhotoConfirmScreenTest.kt](feature/meal/src/test/java/com/nyamnyam/feature/meal/ui/mealphoto/MealPhotoConfirmScreenTest.kt) |
| [android/feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealphoto/MealPhotoScreen.kt](feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealphoto/MealPhotoScreen.kt) | 직접 호출 없음 | MealPhotoActions | [GMealScreensTest.kt](feature/meal/src/test/java/com/nyamnyam/feature/meal/ui/GMealScreensTest.kt) (공유 타입)<br>[MealPhotoScreenTest.kt](feature/meal/src/test/java/com/nyamnyam/feature/meal/ui/mealphoto/MealPhotoScreenTest.kt) |
| [android/feature/member/src/main/java/com/nyamnyam/feature/member/ui/login/LoginScreen.kt](feature/member/src/main/java/com/nyamnyam/feature/member/ui/login/LoginScreen.kt) | 직접 호출 없음 | 없음 | 없음 |
| [android/feature/member/src/main/java/com/nyamnyam/feature/member/ui/my/MyScreen.kt](feature/member/src/main/java/com/nyamnyam/feature/member/ui/my/MyScreen.kt) | 직접 호출 없음 | MyActions | [GMemberScreensTest.kt](feature/member/src/test/java/com/nyamnyam/feature/member/ui/g/GMemberScreensTest.kt) (공유 타입)<br>[MyScreenTest.kt](feature/member/src/test/java/com/nyamnyam/feature/member/ui/my/MyScreenTest.kt) |
| [android/feature/member/src/main/java/com/nyamnyam/feature/member/ui/onboarding/OnboardingScreen.kt](feature/member/src/main/java/com/nyamnyam/feature/member/ui/onboarding/OnboardingScreen.kt) | 직접 호출 없음 | OnboardingActions. OnboardingTitle은 G에서 쓰지 않지만 기존 OnboardingSteps.kt가 참조한다. | [GMemberScreensTest.kt](feature/member/src/test/java/com/nyamnyam/feature/member/ui/g/GMemberScreensTest.kt) (공유 타입) |
| [android/feature/member/src/main/java/com/nyamnyam/feature/member/ui/profile/ProfileScreen.kt](feature/member/src/main/java/com/nyamnyam/feature/member/ui/profile/ProfileScreen.kt) | 직접 호출 없음 | ProfileActions | [GMemberScreensTest.kt](feature/member/src/test/java/com/nyamnyam/feature/member/ui/g/GMemberScreensTest.kt) (공유 타입)<br>[ProfileScreenTest.kt](feature/member/src/test/java/com/nyamnyam/feature/member/ui/profile/ProfileScreenTest.kt) |
| [android/feature/member/src/main/java/com/nyamnyam/feature/member/ui/withdrawal/WithdrawalScreen.kt](feature/member/src/main/java/com/nyamnyam/feature/member/ui/withdrawal/WithdrawalScreen.kt) | 직접 호출 없음 | WithdrawalActions | [GMemberScreensTest.kt](feature/member/src/test/java/com/nyamnyam/feature/member/ui/g/GMemberScreensTest.kt) (공유 타입)<br>[WithdrawalScreenTest.kt](feature/member/src/test/java/com/nyamnyam/feature/member/ui/withdrawal/WithdrawalScreenTest.kt) |
| [android/feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/recorddetail/WorkoutRecordDetailScreen.kt](feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/recorddetail/WorkoutRecordDetailScreen.kt) | 직접 호출 없음 | 없음 | 없음 |
| [android/feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/recordlist/WorkoutRecordListScreen.kt](feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/recordlist/WorkoutRecordListScreen.kt) | 직접 호출 없음 | G는 새 gFailedNotice를 사용한다. 기존 FailedNotice는 기존 WorkoutRecordDetailScreen에서만 쓴다. | 없음 |
| [android/feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/routinelist/RoutineListScreen.kt](feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/routinelist/RoutineListScreen.kt) | 직접 호출 없음 | 없음 | [RoutineListScreenTest.kt](feature/workout/src/test/java/com/nyamnyam/feature/workout/ui/routinelist/RoutineListScreenTest.kt) |
| [android/feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/schedule/WorkoutScheduleScreen.kt](feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/schedule/WorkoutScheduleScreen.kt) | 직접 호출 없음 | 없음 | [WorkoutScheduleScreenTest.kt](feature/workout/src/test/java/com/nyamnyam/feature/workout/ui/schedule/WorkoutScheduleScreenTest.kt) |
| [android/feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/workoutfinish/WorkoutFinishScreen.kt](feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/workoutfinish/WorkoutFinishScreen.kt) | 직접 호출 없음 | 없음 | [WorkoutFinishScreenTest.kt](feature/workout/src/test/java/com/nyamnyam/feature/workout/ui/workoutfinish/WorkoutFinishScreenTest.kt) |
| [android/feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/workouthome/WorkoutHomeScreen.kt](feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/workouthome/WorkoutHomeScreen.kt) | 직접 호출 없음 | 없음 | [WorkoutHomeScreenTest.kt](feature/workout/src/test/java/com/nyamnyam/feature/workout/ui/workouthome/WorkoutHomeScreenTest.kt) |

### Screen 밖에서 먼저 확인할 코드

| 위치 | 확인한 의존·미사용 코드 | 정리 조건 |
| --- | --- | --- |
| [android/feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealphoto/MealPhotoRoute.kt](feature/meal/src/main/java/com/nyamnyam/feature/meal/ui/mealphoto/MealPhotoRoute.kt) | private MealPhotoConfirmContent는 선언만 남았다. Route는 GMealPhotoConfirmContent를 호출한다. | 기존 함수와 그 함수만 쓰는 기존 Screen import도 함께 정리한다. |
| [android/feature/member/src/main/java/com/nyamnyam/feature/member/ui/onboarding/OnboardingSteps.kt](feature/member/src/main/java/com/nyamnyam/feature/member/ui/onboarding/OnboardingSteps.kt) | 기존 단계 UI가 OnboardingTitle을 참조한다. | 기존 단계·preview 참조를 확인한다. G 화면은 자체 단계를 그린다. |
| [android/feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/workoutsession/WorkoutSessionSheets.kt](feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/workoutsession/WorkoutSessionSheets.kt) | 세트 고치기·건너뛰기 확인·운동 취소 확인·끝난 시각 시트를 G 화면이 호출한다. | 종료·취소·오류 경로를 보존한다. |
| [android/feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/schedule/WorkoutScheduleSheets.kt](feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/schedule/WorkoutScheduleSheets.kt) | ScheduleSheetHost를 G 일정 화면도 호출한다. | 예약·이동·삭제 확인과 실패 경로를 보존한다. |
| [android/feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/routinelist/WeeklyGoalViews.kt](feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/routinelist/WeeklyGoalViews.kt) | WeeklyGoalSheet를 G 목록이 재사용한다. | 목표 저장·오류·닫기 동작을 보존한다. |
| [android/feature/growth/src/main/java/com/nyamnyam/feature/growth/ui/growthhome/GrowthPathBlock.kt](feature/growth/src/main/java/com/nyamnyam/feature/growth/ui/growthhome/GrowthPathBlock.kt) | GrowthPathBlock·GrowthPathConnector를 GGrowthHomeScreen이 재사용한다. | 날짜 판정·운동 표시·접근성 설명을 유지한다. |
| [android/feature/growth/src/main/java/com/nyamnyam/feature/growth/ui/growthhome/BadgeEarnedSheet.kt](feature/growth/src/main/java/com/nyamnyam/feature/growth/ui/growthhome/BadgeEarnedSheet.kt) | G1이 기존 KkugiBottomSheet·KkugiTheme을 사용한다. | 301의 확인·재표시 정책을 보존한 채 GTheme 안으로 이관한다. |

성장 길은 GrowthHomeLayout.kt의 치수 함수와 캐릭터 재생 코드도 재사용한다.
기존 GrowthHomeScreen 삭제와 이 보조 파일들의 삭제를 구별한다.
성장 debug 샘플 GrowthSampleScreen.kt도 기존 성장 Screen 세 개를 호출한다.
따라서 생산 Route만 검사해서 참조가 없다고 결론 내리면 안 된다.

### 삭제 순서

1. 재사용 중인 하위 composable과 콜백 타입을 G 쪽이나 유지할 별도 파일로 옮긴다.
   composable은 Compose에서 UI를 그리는 함수다.
   기존 동작·저장·확인·오류 콜백을 보존한다.
2. G 화면에서 기존 Screen 의존이 사라졌는지 검사한다.
   MealPhotoConfirmContent 같은 미사용 private 함수와 import도 정리한다.
3. 기존 Screen과 그 검사를 삭제한다.
   테스트 삭제는 사람 확인이 필요하다. 공유 타입을 검사하는 G 테스트는 유지한다.
   기존 검사가 보장하던 동작을 G 화면 검사로 보존한 뒤 삭제 범위를 정한다.
4. 생산·debug·preview·test에서 기존 테마 참조가 0인지 확인한다.
   KkugiTheme·designsystem.component·designsystem.catalog·기존 core 토큰을 각각 검색한다.
   MainActivity는 KkugiTheme을 사용한다. MainTabs·NyamNavHost는 component.KkugiTab을 사용한다.
   기존 테마 제거 전에 셸의 이 의존도 해소한다.
5. 기존 theme/·component/·카탈로그와 불필요한 토큰을 제거한다.
   G 부품·아이콘·글꼴·G 토큰은 참조 관계를 확인해 보존한다.
   [ADR-0033](../docs/adr/0033-android-design-g-adoption.md)의 전체 검사·대표 여정·시각 대조 조건을 충족한다.

다음 명령은 저장소 루트에서 후속 참조 확인에 사용한다.
검색 결과만으로 완전한 의존 분석을 대신하지 않는다. 각 파일의 호출과 import도 확인한다.

```powershell
rg -n 'KkugiTheme|designsystem\.component|designsystem\.catalog' android/app/src android/feature android/designsystem/src
rg -n 'MealPhotoConfirmContent|SessionEditActions|targetText|actualText|OnboardingTitle' android/feature
```

## 5. 확인 필요·후속 API

API는 화면과 서버 사이의 데이터·동작 계약이다.
값이 없는 문제와 Android에서 기존 API를 아직 연결하지 않은 문제를 구별한다.
새 계약은 담당 역할과 합의한 뒤 생성 절차를 따른다.

| 항목 | 현재 처리·후속 조건 | 담당 역할 |
| --- | --- | --- |
| H4 알림함 | 목록·읽음 API(S15P31E101-603)에 연결했다(S15P31E101-615). 기기 등록·OS 권한 안내로 대체하지 않는다. 알림 통합 책임은 확인 필요다. | Member 관리자·Meal 관리자·Coaching 관리자·Android 공통 |
| W2 AI 루틴 | 추천·추천 이유·재추천 계약을 확정한다. 수동 루틴 저장은 추천이 아니다. 지금 W2 모양은 규칙 추천 화면이 쓴다(S15P31E101-645). | Workout 관리자 |
| C1 리포트 | 본문·목록·기간 선택 계약을 확정한다. 마이 리포트 행도 그전에는 숨긴다. | Coaching 관리자·Member 관리자 |
| C3 저녁 추천 | 음식·영양·이유·발행 조건을 확정한다. 예시 ±20%를 확정 정책으로 쓰지 않는다. | Coaching 관리자·Meal 관리자 |
| C4 영양 채팅 | 로그인·온보딩 회원용 Spring SSE에 연결했다. 화면을 닫으면 대화를 지우며 영구 저장과 자동 재전송은 하지 않는다. | Coaching 관리자 |
| M3·M4·M5·M8 표준 인분 | 1인분 중량·단위 이름 계약이 없다. 그전에는 g와 실제 영양을 사용한다. | Meal 관리자 |
| M3 일치율·탐지 상자 | 회원 인식 응답에 값이 없다. 후보 순위나 관리자용 값으로 추정하지 않는다. | Meal 관리자·AI·ML 트랙 |
| M2 진행률·남은 시간 | 계약에 없다. 불확정 진행 표시를 유지한다. | Meal 관리자 |
| M7 영양소별 목표·목록 사진·과거 목표 | 목표 환산 정책과 응답 매핑을 먼저 확인한다. 과거 목표 비율은 계약 보강이 필요하다. 신규 API 필요 여부는 항목별로 확인한다. | Meal 관리자·Coaching 관리자 |
| W3 반복 요일·세트 사이 휴식 | 날짜 예약과 다른 기능이다. 반복 정책과 저장 계약을 따로 합의한다. 루틴 단위 휴식도 저장할 칸이 없어 종목마다 둔다(S15P31E101-646). | Workout 관리자 |
| W4 복수 선택 | 루틴 편집은 고른 순서의 ID 목록(`LongArray`)을 돌려받는다(S15P31E101-645). 세션의 종목 추가에도 쓸지는 따로 정한다. | Workout 관리자·Android 공통 |
| W8·W9 총 볼륨 | 시간식·횟수식·보조 중량을 포함할 합산 의미를 먼저 정한다. | Workout 관리자 |
| W8·W9 PR·소모 kcal, G2 PR 뱃지 | PR은 개인 최고 기록이다. 확정 결과와 소모량 계약이 없다. Q-GROWTH-07 결정 전에는 PR 뱃지를 노출하지 않는다. | Workout 관리자·Growth 관리자·Coaching 관리자 |
| C2 기간 변화량·추세 값 | 그래프는 기록 값을 그대로 이은 선으로 넣었다(S15P31E101-604). 기간 변화량과 계산한 추세 값의 표시는 추세 보류 정책(REQ-COACH-10)을 먼저 확인한다. Health Connect는 폐기 범위다. | Coaching 관리자 |
| G1 획득 시트 | API 후속이 아니다. main에 병합된 301의 기존 테마 화면을 G로 옮긴다. | Growth 관리자 |
| Y3 재계산 선택·미리보기 | GET /coaching-plan/me와 POST /recalc-choice는 있다. 선택 UI 연결이 남았다. 새 목표 미리보기 값은 계약에 없다. | Coaching 관리자·확인 필요(홈 연결) |
| 홈 소유·성장 진입 안내 | 홈 담당 역할을 확정한다. 새 뱃지·리포트 노출 조건은 기능별로 합의한다. | 확인 필요·Android 공통 |
| U8·API 후속 업무 키 | 이 문서는 후속 Jira를 생성하지 않는다. 구현 전 기존 업무와 중복 및 담당을 확인한다. | Android 공통·각 컨텍스트 관리자 |

워치·폰 연동·심박·자동 증량은 API만 추가하면 복구할 기능으로 취급하지 않는다.
[워치 폐기 ADR](../docs/adr/0031-drop-watch-app-for-widget.md)의 결정과 현행 요구사항을 먼저 확인한다.
[역할 분배](../docs/roles.md)는 도메인 계약 소유와 공통 경로 리뷰 책임을 정한다.

## 6. 이 문서의 확인 범위

화면 ID·파일 존재·Route 호출·공유 선언·테스트 직접 참조를 소스로 대조했다.
로컬 플랜의 구현 결과와 현재 코드가 다르면 현재 코드를 기준으로 정리했다.
예를 들어 공통 입력칸은 통합 완료 상태이며, G1은 기존 테마 연결이 이미 존재한다.

통합 브랜치는 최신 main을 합친 뒤 core·designsystem·app·feature 6개 모듈의 check와 Konsist 테스트를 통과했다.
실제 계정·카메라·360dp·큰 글씨·TalkBack의 통과 여부는 화면별 개선 때 확인한다. 이 문서로 보증하지 않는다.
검증 명령은 [Android 검증 안내](README.md#검증-명령-harnessjson-저장소-루트에서)를 따른다.

## 7. 시안 갱신 뒤 다시 볼 화면 (2026-11-11)

S15P31E101-639에서 시안 HTML이 바뀌었다. 아래 화면은 1장의 상태를 그대로 믿지 말고 새 시안과 다시 비교한다.
새 화면은 모두 미이관이다. 이관은 화면별 후속 업무로 만든다.

| 화면 ID | 시안에서 바뀐 것 | 담당 역할 |
| --- | --- | --- |
| M4 → M21 | 양 고치기 시트를 음식 고치기 창으로 바꿨다. 위에 음식 사진, 아래에 음식·인분·무게, 삭제와 확인 | Meal 관리자 |
| M5, M15 | 음식 찾기를 한 화면으로 합쳤다. 검색어가 없으면 최근 기록한 음식, 있으면 검색 결과다. M15는 사진 없이 기록하는 입구다 | Meal 관리자 |
| M7 | 칼로리 카드와 동심원 영양 카드, 세로 타임라인으로 바꿨다. 끼니 카드에 > 표시, 머리줄에 검색 단추가 있다 | Meal 관리자 |
| M8 | 휴지통을 지웠다. 지우기는 M12 위 오른쪽으로 옮겼다 | Meal 관리자 |
| M9 | 시안에서 지웠다 | Meal 관리자 |
| M10~M14, M16~M20, M22 | 새 화면. 저장 직후, 새 뱃지, 식사 고치기·지우기, 끼니·시각, 목록에 없는 음식, 추천받은 음식 기록, 식사 달력, 빈 날, 불러오는 중, 음식 지우기 | Meal 관리자 |
| W1, W3 | 시안 3에서 채택한 화면으로 바꿨다. W1의 워치 단추를 지웠다 | Workout 관리자 |
| W5 | ± 버튼을 무게·횟수 휠과 무게 단위 나눔 단추로 바꿨다. 세트 추가는 목록 맨 아래에 있다 | Workout 관리자 |
| W7, R1~R4 | 시안에서 지웠다 | Workout 관리자 |
| W8, W9 | 심박을 지웠다 | Workout 관리자 |
| W10~W16 | 새 화면. 운동 기록 목록과 빈 상태, 세트 추가·지우기, 운동 끝내기 확인, 다음 종목, 루틴 없음 | Workout 관리자 |
| C5 | 새 화면. 체중 적기 | Coaching 관리자 |
