# 논리 ERD

| 항목 | 값 |
|---|---|
| 상태 | 초안 (제안). 백엔드 공통 담당과 각 컨텍스트 관리자 확정 전 |
| 범위 | MySQL 업무 DB(Spring만 쓰기). 폰 Room은 11장에서 범위만 적는다 |
| 관련 | [기획서 3.1·5.2](../renewal/plan.md), [스키마 규칙](./schema-rules.md), [ADR-0003](../adr/0003-phone-offline-workout-only.md)(ADR-0014·0023으로 대체), [ADR-0023](../adr/0023-phone-offline-write-workout-only.md), [ADR-0007](../adr/0007-backend-feature-package.md), [ADR-0008](../adr/0008-domain-events.md), [ADR-0011](../adr/0011-mlflow-and-ai-ml-split.md), [ADR-0013](../adr/0013-rest-fcm-sse.md) |

논리 모델이므로 타입은 뜻만 적는다. 물리 타입·길이·인덱스 이름은 [스키마 규칙](./schema-rules.md)을 따른다.
`(가정)`은 작성자가 채운 초안이다. 테이블 이름 중 `correction_review`(ADR-0011)와 `member_device`(ADR-0013)는 이미 ADR에 적힌 이름이다.
ADR-0011의 `meal_prediction`·`meal_correction`은 S15P31E101-174·175에서 사진 인식 테이블과 계산으로 대신해 두지 않는다(3장).

## 1. 도메인 간 참조 규칙

- 테이블은 소유 도메인의 `domain/{x}/model/` 객체에 매핑한다. 다른 도메인의 model·infrastructure·옛 entity·repository를 쓰지 않는다(ADR-0021·0008).
- 도메인 경계를 넘는 참조는 **ID 값만** 둔다(`member_id`처럼). JPA 연관관계를 걸지 않고, DB 외래 키도 선언하지 않는다 (가정, 스키마 규칙 5장).
- 다른 도메인의 상세가 필요하면 그 도메인의 공개 조회 서비스를 부른다. 조인하지 않는다.
- 이벤트로 넘어온 ID(`mealId`, `sessionId`)는 멱등 키로 저장한다(`xp_log.source_id` 등).
- 위 문장의 `xp_log`는 이전 초안의 예시다. XP 기능은 폐기했으므로 신규 구현에 사용하지 않는다. 현행 기능의 멱등 키는 해당 기능의 설계에서 정한다.

```mermaid
erDiagram
    MEMBER ||--o{ MEAL : "member_id"
    MEMBER ||--o{ WORKOUT_SESSION : "member_id"
    MEMBER ||--o| PROGRAM : "member_id"
    MEMBER ||--o| GROWTH_STATUS : "member_id"
    MEMBER ||--o{ CORRECTION_REVIEW : "reviewer_id"
    MEAL_PHOTO_RECOGNITION ||--o| CORRECTION_REVIEW : "photo_recognition_id"
```

위 그림은 도메인 사이의 ID 참조만 보여준다. 도메인 안의 관계는 아래 절에 있다.

## 2. Member

소유 C. 계정·온보딩·프로필·기기.

```mermaid
erDiagram
    member ||--o{ social_account : "has"
    member ||--o| member_profile : "has"
    member ||--o{ member_device : "has"
    member ||--o{ member_notification : "receives"

    member {
        bigint id PK
        varchar nickname
        varchar status "ACTIVE, DEACTIVATED"
        varchar role "USER, ADMIN"
        datetime onboarded_at "null이면 온보딩 전"
        datetime deactivated_at "탈퇴 시각"
        datetime created_at
        datetime updated_at
    }
    social_account {
        bigint id PK
        bigint member_id FK
        varchar provider "KAKAO, GOOGLE, EMAIL_DEV(개발용), REVIEW(심사용)"
        varchar provider_user_id
        varchar email "provider가 주면 저장, 없으면 null"
        datetime created_at
    }
    member_profile {
        bigint member_id PK "member 1:1"
        varchar gender "MALE, FEMALE"
        date birth_date "온보딩 필수"
        decimal height_cm
        decimal weight_kg "온보딩 시작 체중. 이후 바뀌지 않는다. 현재 몸무게는 Coaching weight_record"
        varchar activity_level "SEDENTARY, LIGHT, MODERATE, ACTIVE, VERY_ACTIVE. 온보딩 필수(Q-MEMBER-04)"
        varchar health_goal "LOSE, MAINTAIN, GAIN"
        varchar avatar "프로필 꾸기 그림. FRONT(기본), IDLE, SMILE, SPARK, WINK, WOW, CALM, CURIOUS(S15P31E101-336)"
        datetime created_at
        datetime updated_at
    }
    member_device {
        bigint id PK
        bigint member_id FK
        varchar install_id "Firebase 설치 ID. 유일"
        varchar fcm_token "유일"
        datetime created_at
        datetime updated_at "주인이나 토큰이 마지막으로 바뀐 시각. 같은 값의 재등록은 갱신하지 않는다"
    }
    member_notification {
        bigint id PK
        bigint member_id FK
        varchar notification_key "알림 키. 회원별 유일"
        varchar type "알림 키의 콜론 앞부분. LAST_MEAL, WEEKLY_REPORT"
        varchar title
        varchar body
        json data "폰이 화면을 열 때 쓰는 추가 데이터"
        datetime sent_at "마지막으로 보낸 시각"
        datetime read_at "null이면 안 읽음"
        datetime created_at
        datetime updated_at
    }
```

- `social_account(provider, provider_user_id)` 유일. 한 회원에 provider당 하나.
- `EMAIL_DEV`는 소셜 로그인 심사가 늦어질 때 쓰는 개발용 로그인이다(기획서 8장 리스크 표). 운영에서는 인공 트래픽용으로 켜며, 인공 회원은 이메일이 `lt-<번호>@synthetic.kkugi.test`인 `EMAIL_DEV` 회원이다([인증 설계](auth.md) 5.5절 6항).
- `REVIEW`는 Play 심사용 테스트 계정이다. `provider_user_id`는 늘 `test`이고 비밀번호는 저장하지 않는다(인증 설계 5.7절, S15P31E101-312).
- `member_profile`의 항목과 값은 요구사항 Q-MEMBER-04의 결정을 따른다. 성별, 생년월일, 활동량, 건강 목표는 목표 칼로리 산식(`ai/docs/nutrition-calculation.md`)의 입력과 같은 값을 쓴다. 활동량은 온보딩 필수 항목이다(Q-MEMBER-04 결정, 2026-10-19). 키·몸무게·생년월일의 범위는 Q-MEMBER-12를 따른다. 닉네임은 `member.nickname`에 둔다.
- 탈퇴(REQ-MEMBER-10)하면 `member`는 `DEACTIVATED`와 `deactivated_at`을 남기고 `nickname`·`onboarded_at`을 비운다. 같은 회원의 `member_profile`과 `social_account` 행은 지운다. 회원 행은 다른 도메인이 쓰는 회원 ID의 주인이라 지우지 않는다(S15P31E101-282).
- `member.role`은 관리자 화면 접근(REQ-MEMBER-13, 관리자 별도 트랙)에 쓴다. 마이그레이션을 한 번으로 끝내기 위해 첫 테이블부터 둔다. 관리자 지정 방법은 Q-MEMBER-11에서 정한다.
- `member_device`는 폰 하나에 행 하나다. `install_id`와 `fcm_token`이 각각 유일하고, 같은 폰의 새 등록은 주인과 토큰을 덮어쓴다. 탈퇴하면 그 회원의 행을 지운다(REQ-MEMBER-12, Q-MEMBER-15, [Member 모델](./models/member.md) 2.2절, S15P31E101-361).
- `member_notification`은 회원에게 보낸 알림이다. `(member_id, notification_key)`가 유일하고, 같은 키를 다시 보내면 내용과 `sent_at`을 덮어쓰고 `read_at`을 비운다. 시험 알림(키 `TEST`)은 남기지 않는다. 탈퇴하면 그 회원의 행을 지운다. 오래된 행의 정리는 아직 없다([Member 모델](./models/member.md) 2.2절 받은 알림, S15P31E101-603).
- 인증 토큰·블랙리스트는 Redis에 둔다 (가정). 테이블 없음.

## 3. Meal

소유 A. 식사 기록과 예측·수정 쌍.

```mermaid
erDiagram
    meal ||--|{ meal_item : "has"
    food ||--o{ meal_item : "food_id"
    meal_photo_recognition ||--|| meal_photo : "photo_id"
    meal_photo_recognition ||--o{ meal_photo_recognition_candidate : "RECOGNIZED only"
    food ||--o{ meal_photo_recognition_candidate : "food_id"
    meal_photo_recognition |o--o| meal : "photo_recognition_id, unique"

    food {
        bigint id PK
        varchar source_id "원본 식품코드, 유일. 개인 음식은 MEMBER:UUID"
        varchar name "원본 이름, 업체별 동명 상품 허용"
        varchar brand_name "업체 없는 일반 음식은 null"
        varchar catalog_source "적재 출처, MFDS_FOOD 또는 RDA_FCT. 개인 음식은 MEMBER"
        bigint owner_member_id "개인 음식을 만든 회원, 공용과 탈퇴 회원은 null"
        json source_metadata "공식 이름, 식품군, 원본 출처, 이용 조건, 1인분 근거"
        decimal kcal_per_100g
        decimal carbohydrate_g_per_100g
        decimal protein_g_per_100g
        decimal fat_g_per_100g
        int serving_grams "목록의 1인분 1-5000, 미상은 null"
        boolean is_active "지우지 않고 제공 중단"
        datetime created_at
        datetime updated_at
    }
    meal {
        bigint id PK
        char client_uuid "폰이 만든 식사 ID, 유일"
        int client_revision "마지막으로 적용한 저장 순번, 기본 1"
        bigint member_id "Member ID 참조. 탈퇴하면 사진 식사만 null로 남는다"
        varchar meal_type "BREAKFAST, LUNCH, DINNER, SNACK (가정)"
        datetime eaten_at
        bigint photo_recognition_id FK "사진 식사만, 유일"
        int photo_candidate_count "0-3. 모든 영역 후보 수 합. 확인에 쓰지 않음. 삭제 여부는 S15P31E101-661"
        bigint version "낙관적 잠금"
        datetime deleted_at "soft delete"
        datetime created_at
        datetime updated_at
    }
    meal_item {
        bigint meal_id PK,FK
        int item_order PK
        bigint food_id FK "Food DB에 없으면 null"
        varchar food_name "표시용 스냅샷"
        int grams
        decimal kcal_per_100g
        decimal carbohydrate_g_per_100g
        decimal protein_g_per_100g
        decimal fat_g_per_100g
        int candidate_region_no "사진 후보에서 온 항목만. candidate_rank와 짝"
        int candidate_rank "사진 후보에서 온 항목만. 영역 안 순번"
        datetime created_at
        datetime updated_at
    }
    meal_photo {
        bigint id PK
        varchar format "JPEG, PNG, WEBP"
        int size_bytes "1-10485760"
        varchar object_key UK "S3 객체 키 meal-photos/yyyy/MM/UUID.확장자. S3로 옮기기 전 사진은 없음(S15P31E101-387)"
        mediumblob content "S3로 옮기기 전 사진의 바이트. 새 사진은 없음. S15P31E101-390이 지운다"
        datetime created_at
    }
    meal_photo_recognition {
        bigint id PK
        bigint member_id "Member ID 참조. 탈퇴하면 null"
        bigint photo_id FK "유일"
        char client_uuid UK "폰이 사진마다 만든 요청 식별 값. 없을 수 있음(S15P31E101-719)"
        varchar status "RECOGNIZED, FAILED"
        varchar failure_reason "FAILED만: TIMEOUT, UNAVAILABLE, REJECTED, ERROR, INVALID_RESPONSE"
        varchar model_name "RECOGNIZED만"
        varchar model_version "RECOGNIZED만"
        varchar model_stage "없을 수 있음"
        datetime created_at "인식 시각"
    }
    meal_photo_recognition_candidate {
        bigint recognition_id PK
        int region_no PK "영역 번호, 1부터. 지금은 사진 전체 1"
        decimal box_x "영역 상자 0-1. 사진 전체 영역이면 상자 네 칸 모두 null"
        decimal box_y
        decimal box_width
        decimal box_height
        int candidate_rank PK "영역 안 순위 1-3"
        varchar model_food_code "모델 분류 코드"
        decimal confidence "0-1, 회원에게 보내지 않음"
        bigint food_id FK "이름이 같은 음식도 라벨 대응표 음식도 없으면 null"
        varchar food_name
        int grams "기준 중량, 목록에 없으면 0"
        decimal kcal_per_100g "시점 값, 목록에 없으면 0"
        decimal carbohydrate_g_per_100g
        decimal protein_g_per_100g
        decimal fat_g_per_100g
        datetime created_at
    }
```

- 사진 인식(`meal_photo_recognition`·`meal_photo_recognition_candidate`·`meal_photo`)은 식사보다 먼저 생기고 만든 뒤 바뀌지 않으며 지우지 않는다. 인식에 실패한 사진도 남는다(모델 문서 2.2, REQ-NF-09, Q-MEAL-18, S15P31E101-174). `client_uuid`는 같은 사진의 다시 보내기를 가리는 값이고 `uk_meal_photo_recognition_client_uuid`로 유일하다. 값 없이 보낸 요청과 그 전의 행은 null이며, 유일 제약은 null을 여럿 허용한다(S15P31E101-719).
- 식사 하나는 사진 인식 하나를 선택적으로 가리킨다. 사진 인식 하나로는 식사 하나만 만들 수 있고, 식사가 지워져도 연결과 원본 후보는 남는다. 후보는 `meal_item`의 (`candidate_region_no`, `candidate_rank`)로 가리킨다. 사진 인식 후보는 영역마다 한 음식의 대안 1~3개이고, 영역 상자는 그 영역의 후보 행마다 같은 값으로 둔다(S15P31E101-660). 그 전의 후보("서로 다른 음식")는 순위 n을 영역 n의 1순위로 옮겼다(`V202611131001`). 이 이전 뒤에는 옛 코드로 되돌릴 수 없다. 수정 여부는 항목과 원본 후보를 비교해 계산하므로 별도의 `meal_correction` 테이블이 없다(S15P31E101-175).
- 회원이 탈퇴하면(`MemberWithdrawn`) 그 회원의 `meal_photo_recognition`과 사진 식사(`photo_recognition_id`가 있는 `meal`, 지운 식사 포함)는 `member_id`만 null로 바꿔 비식별화하고 남긴다. 사진 없는 `meal`과 그 `meal_item`은 지운다. `ck_meal_member_id_or_photo`가 사진 없는 식사의 `member_id`가 null이 되는 것을 막는다(REQ-NF-09, Q-NF-04, S15P31E101-283). `meal_photo_recognition`의 회원 ID 지우기는 `idx_meal_photo_recognition_member_id`로 그 회원의 행만 찾는다. 다만 MySQL REPEATABLE READ에서는 인덱스에서 그 회원 값의 앞뒤 간격도 잠근다. 그래서 정리가 커밋될 때까지, 인덱스에서 바로 아래에 있는 회원과 위아래 이웃 사이의 ID를 가진 회원의 새 사진 인식 저장이 잠깐 기다릴 수 있다. 탈퇴 회원의 ID가 인덱스에서 가장 크면 그보다 큰 ID를 가진 회원의 저장이 모두 기다린다. 정리 트랜잭션이 짧아 기다림도 짧다(S15P31E101-311).
- `ml/datasets`는 이 테이블을 읽기만 한다(ADR-0011). 검수 결과는 Admin의 `correction_review`가 사진 인식 ID로 가리킨다(7장).
- `food`는 음식 목록 테이블이다. 식약처 음식 CSV와 농촌진흥청 국가표준식품성분 DB 10.4 엑셀을 전처리한다. 생성한 `R__meal_food_seed.sql`은 Spring Flyway로 적용한다. 원본·정규화 데이터는 저장소 밖에 보관한다. `source_id` upsert로 ID를 유지하고 해당 `catalog_source`에서 사라진 음식만 비활성화한다. 실행 절차는 [음식 적재](../../scripts/food_catalog/README.md)에 있다.
- 적재 출처는 식약처의 `MFDS_FOOD`와 국가표준의 `RDA_FCT`다. 국가표준의 `source_id`는 원본 식품코드다. `source_metadata`에는 `official_name`, `food_group`, `source_attribution`, `db_version`, `license`, `serving_basis`를 보존한다. DB 버전은 `10.4`, 이용 조건은 `KOGL-1`이다. 식약처의 원본 중량·단위·기원·날짜도 보존한다. 화면 이름(`name`)은 두 출처 모두 이름 규칙과 보정표(`scripts/food_catalog/display_names.csv`)로 만들고, 원본 이름은 `source_metadata.official_name`에 보존한다. 사진 인식이 이름 글자로 음식을 찾으므로 밑줄이 없는 식약처 이름은 바꾸지 않는다.
- 식약처의 1인분은 음식별 원본 `숫자g` 중량을 우선한다. 모든 분류의 100g 표기는 분류 대표값을 쓴다. 간편조리세트는 규칙표로 채운다. 분류 대표값이 없으면 100g 표기의 1인분은 NULL이다. 빈값이나 g이 아닌 값도 규칙표를 쓴다. 분류 대표값은 국·탕 400g, 찌개·전골 300g, 죽 400g이다. 비브랜드의 원본 중량이 1,000g을 넘으면 분류 대표값을 쓴다. 없으면 NULL로 두고 원본만 보존한다. 근거에는 원본 무게를 대표값으로 나눈 인분 수를 반올림해 남긴다. 브랜드 `D2xx`의 원본 중량이 1,000g을 넘으면 원본의 절반을 먼저 적용한다. 절반은 정수 g으로 반올림하고 0.5는 올린다. 원본 문자열은 보존한다. 근거는 `원본 식품중량의 절반(팀 가정, 공식 근거 없음, 2026-11-06 결정)`으로 남긴다.
- 국가표준의 조리된 고기·생선은 200g을 쓴다. 나머지는 근거가 있는 규칙표로 채운다. mL 기준 1인분은 승인된 1mL=1g 기준으로 환산한다. 주류와 근거가 없는 식품은 NULL로 둔다. 적용 근거는 `source_metadata.serving_basis`에 남긴다. 저장된 식사 항목의 시점 값은 바꾸지 않는다(S15P31E101-544).
- 원본 중량이 소수이면 정수 g으로 반올림하고 0.5는 올린다. 원본 문자열은 `source_metadata.source_weight`에 보존한다. 근거는 `serving_basis`에 `원본 식품중량(반올림)`으로 남긴다.
- 국가표준의 품종·재배 변형은 기준 식품만 남긴다. 기준 행이 다른 사유로 빠졌으면 식품코드가 가장 작은 포함 가능 변형 하나를 남긴다. 식약처와 중복된 기준 식품은 이미 제공 중인 것으로 본다. 부위·조리·재료·영양 강화 차이는 품종 변형으로 제외하지 않는다. 제외 사유는 `cultivar_variant`로 기록한다.

음식 목록의 재료 생것은 이름의 모든 항목에서 판단한다. 생것이 있어도 조리 상태가 함께 있으면 유지한다.
육류·어패류의 냉동 원물은 제외한다. 주류는 열량 검산에서만 예외로 둔다.
추천 후보는 식약처와 기존 출처 미지정 행만 쓴다. 검색과 사진 이름 매칭은 국가표준도 포함한다.

## 4. Workout

소유 B. 폰 운동 기록은 MVP1, 소모 칼로리·PR은 MVP2다. 워치 기록은 폐기했다(2026-11-02, [ADR-0031](../adr/0031-drop-watch-app-for-widget.md)). 서버 테이블이며 Room 스키마는 11장.

`exercise`는 구현되어 있다. 나머지는 2026-10-19 Workout 결정에 맞춰 보완한 논리 설계 후보이며 아직 DB에 적용하지 않았다. 물리 컬럼·외래 키·삭제 방식·트랜잭션 경계·API 형식은 후속 구현 플랜에서 검토한다. 특히 기존의 날짜가 있는 `routine`과 목표값 하나를 공유하는 `routine_exercise`를 그대로 구현하지 않는다. 규칙은 [Workout 모델](./models/workout.md), 범위는 [구현 범위 검토](./workout-scope.md)를 따른다.

```mermaid
erDiagram
    routine ||--|{ routine_exercise : "has"
    exercise ||--o{ routine_exercise : "exercise_id"
    routine_exercise ||--|{ routine_set_target : "per-set targets"
    routine |o--o{ routine_schedule : "nullable after completion"
    %% 완료 기록의 routine_id·schedule_id는 출처 값이며 원본에 FK를 두지 않는다.
    workout_session |o--o| routine_schedule : "completed_session_id unique"
    workout_session ||--o| workout_record : "payload removed on deletion"
    workout_record ||--|{ workout_record_exercise : "START and PERFORMED"
    exercise ||--o{ workout_record_exercise : "exercise_id"
    workout_record_exercise ||--o{ workout_record_set : "targets and results"
    exercise ||--o{ personal_record : "exercise_id"
    workout_session ||--o{ personal_record : "achieved in"
    workout_session ||--o{ adjustment : "from_session_id"
    ai_routine_recommendation ||--o| ai_routine_recommendation_job : "recommendation_id"

    exercise {
        bigint id PK
        varchar source_id "원본 ID, 유일"
        varchar name_ko
        varchar name_en
        varchar body_part "LOWER_BODY, BACK, CHEST, SHOULDER, ARM, CORE, CARDIO"
        varchar record_type "nullable 확장: WEIGHT_REPS, REPS, DURATION"
        varchar weight_type "nullable 확장: EXTERNAL, ADDITIONAL, ASSISTANCE, NONE"
        varchar equipment "BARBELL, DUMBBELL, CABLE, MACHINE, SMITH_MACHINE, PLATE, BODYWEIGHT"
        tinyint is_active "제공 여부"
        varchar start_image "nullable. 시작 자세 그림 파일 이름"
        varchar end_image "nullable. 끝 자세 그림 파일 이름"
        datetime created_at
        datetime updated_at
    }
    routine {
        bigint id PK
        bigint member_id "Member ID 참조"
        varchar name "1-50자, 같은 이름 허용"
        datetime created_at
        datetime updated_at
    }
    routine_schedule {
        bigint id PK
        bigint member_id "Member ID 참조"
        bigint routine_id FK "완료 연결 일정은 루틴 삭제 뒤 null"
        date scheduled_date "같은 날짜에 여러 일정 허용"
        bigint completed_session_id FK, UK "nullable, 상세 삭제 뒤에도 연결 유지"
        datetime created_at
        datetime updated_at
    }
    routine_exercise {
        bigint id PK
        bigint routine_id FK
        bigint exercise_id FK
        int sort_order
        int rest_seconds "기본 90초. 허용 범위 D27"
        varchar record_type "선택 당시 WEIGHT_REPS, REPS, DURATION"
        varchar weight_type "선택 당시 EXTERNAL, ADDITIONAL, ASSISTANCE, NONE"
        datetime created_at
        datetime updated_at
    }
    routine_set_target {
        bigint id PK
        bigint routine_exercise_id FK
        int set_no
        int target_reps
        decimal target_weight_kg
        int target_duration_seconds
        datetime created_at
        datetime updated_at
    }
    workout_session {
        bigint id PK
        char client_uuid UK "기기 생성 UUID, 전역 유일"
        bigint member_id "회원 소유, Member FK 없음"
        datetime created_at "서버 처음 저장 시각(한국 시간). 주간 판정 근거"
        datetime updated_at
        datetime deleted_at "상세 삭제 뒤 남는 최소 표식"
    }
    workout_record {
        bigint id PK
        bigint session_id FK, UK
        bigint routine_id "nullable 출처 ID, FK 없음"
        bigint schedule_id "nullable 출처 ID, FK 없음"
        date scheduled_date_snapshot "원래 예정일, 귀속일 아님"
        varchar routine_name_snapshot "시작 당시 이름"
        datetime started_at "Asia/Seoul DATETIME(6)"
        datetime ended_at "Asia/Seoul DATETIME(6)"
        datetime created_at
    }
    workout_record_exercise {
        bigint id PK
        bigint record_id FK
        varchar composition "START 또는 PERFORMED"
        int sort_order "구성별 종목 순번, 부모와 함께 유일"
        int origin_start_order "추가 종목이면 null"
        bigint exercise_id FK
        varchar exercise_name "당시 이름"
        varchar record_type "WEIGHT_REPS, REPS, DURATION"
        varchar weight_type "EXTERNAL, ADDITIONAL, ASSISTANCE, NONE"
        int rest_seconds "0-3600"
        tinyint is_skipped "부분 수행의 완료 세트도 보존"
        datetime created_at
    }
    workout_record_set {
        bigint id PK
        bigint record_exercise_id FK
        int set_no "부모와 함께 유일"
        int origin_start_set_no "추가 세트이면 null"
        decimal target_weight_kg
        int target_reps
        int target_duration_seconds
        decimal weight_kg
        int reps
        int duration_seconds
        varchar status "PENDING, COMPLETED, SKIPPED"
        datetime completed_at
        datetime created_at
    }
    personal_record {
        bigint id PK
        bigint member_id "Member ID 참조"
        bigint exercise_id FK
        decimal weight_kg
        int reps
        varchar kind "BASELINE 또는 RECORD"
        bigint session_id FK
        datetime achieved_at
        datetime created_at
    }
    workout_member_lock {
        bigint id PK
        bigint member_id "Member ID 참조, 회원당 하나"
        datetime created_at
    }
    ai_routine_recommendation {
        bigint id PK
        bigint member_id "Member ID 참조"
        date week_start_date "받은 주의 월요일(한국 시간)"
        int ordinal "주 안의 순번. 5까지 무료"
        json routines "AI가 고른 루틴. 설문과 설명은 없다"
        tinyint is_medical_notice "의료 안내 여부"
        datetime created_at "한국 시간"
    }
    ai_routine_recommendation_job {
        bigint id PK
        bigint member_id "Member ID 참조"
        char client_request_id "앱이 만든 등록 키(UUID)"
        varchar status "PENDING, RUNNING, SUCCEEDED, FAILED"
        json survey "실행 전까지만 둔다. 끝나면 NULL"
        decimal weight_kg "실행 전까지만 둔다. 끝나면 NULL"
        int attempts "AI 호출 시도 수"
        char lease_token "워커가 claim할 때 만든 값"
        datetime lease_until "lease 만료 시각(DB 시계)"
        bigint recommendation_id FK "성공하면 만든 추천"
        varchar failure_code "실패하면 오류 코드"
        text comment "AI 설명 문장"
        bigint active_member_id "생성 열. 진행 중이면 member_id"
        datetime created_at
        datetime updated_at
        datetime finished_at
    }
    ai_routine_pass {
        bigint member_id PK "Member ID 참조"
        int balance "남은 이용권. 0 이상"
        datetime created_at
        datetime updated_at
    }
    ai_routine_pass_entry {
        bigint id PK
        bigint member_id "Member ID 참조"
        varchar entry_type "GRANT, USE, RESTORE"
        bigint source_id "GRANT는 결제 주문, 나머지는 작업"
        int quantity
        datetime created_at
    }
    adjustment {
        bigint id PK
        bigint member_id "Member ID 참조"
        bigint exercise_id FK
        varchar decision "UP, HOLD, DOWN, VOLUME_UP, DELOAD"
        bigint from_session_id FK
        decimal next_weight_kg
        datetime created_at
    }
```

- `exercise`는 [Workout 모델](./models/workout.md)의 운동이다. 행은 Flyway `R__workout_exercise_seed.sql`이 넣고 고치며 앱은 읽기만 한다. `source_id` 유일(`uk_exercise_source_id`), 지우지 않고 `is_active`로 제공을 멈춘다(REQ-WORKOUT-28).
- 루틴은 재사용 구성이고 `routine_schedule`이 날짜를 가진다. 미수행 일정의 자동 이동이나 날짜당 유일 제약을 두지 않는다. 일정당 완료 세션은 최대 하나다. 취소 후에는 다시 시작할 수 있고 진행 중이면 기존 세션으로 복귀한다. 반복 수행은 새 일정이나 루틴 바로 시작을 사용한다(D48). 새 일정은 오늘 이후로 생성한다(D49).
- 일정 저장은 S15P31E101-118의 2026-10-21 승인 결정을 따른다. `routine_schedule`은 BIGINT UNSIGNED 식별자·회원·nullable 루틴/완료 세션 FK, DATE 예정일과 DATETIME(6) 생성·수정 시각을 가진다. `(member_id, scheduled_date, id)`·`(routine_id, id)` 인덱스를 두고 완료 세션 ID는 nullable 유일 키다. CHECK는 양수 회원과 `routine_id IS NOT NULL OR completed_session_id IS NOT NULL`을 검사한다. Member FK·상태·제거 표식·원본 루틴 사본 컬럼은 없다.
- 루틴 삭제 트랜잭션에서 완료 미연결 일정은 물리 삭제하고, 완료 연결 일정은 routine_id를 null로 분리하여 남긴다. 연쇄 삭제는 쓰지 않는다. 완료 상세를 지워도 workout_session 식별 행과 completed_session_id는 남는다. 기존 미완료 일정의 과거 날짜 이동은 허용하고 완료 뒤 이동은 거절한다(D06·D48·D49).
- 업로드는 기존 UUID 판정을 먼저 유지한다. 신규 기록에 본인 소유 일정이 존재하면 완료 미연결을 검사하고 기록·연결을 함께 저장한다. 없거나 타인 일정이면 기록만 보존하며 출처 ID·예정일 사본을 버리지 않는다. 루틴 ID나 현재 예정일 일치는 요구하지 않는다. workout_record에는 원본 FK·schedule_id 유일 제약을 추가하지 않는다(D50, 관제 Q4).
- 종목별 세트 목표는 서로 다를 수 있다. `target_sets` 하나와 공통 목표값만으로 저장하지 않으며, 목표와 실제 수행값을 구분한다. 무게·횟수 방식은 목표 중량과 횟수, 횟수 방식은 횟수, 시간 방식은 수행 시간 목표만 사용하며 나머지 필드는 null이다. 중량은 DECIMAL(8,2), 횟수·초는 INT이고 D27 범위를 검증한다.
- 루틴 저장은 S15P31E101-113 플랜에서 승인했다(2026-10-21). `routine`·`routine_exercise`·`routine_set_target`을 한 묶음으로 저장한다. 날짜와 source는 넣지 않으며 종목과 세트는 각각 1개 이상이다. 같은 이름·같은 종목의 중복 배치를 허용한다. 순번은 1부터 연속이고 중량은 DECIMAL(8,2), 목표의 불필요한 필드는 null이다. 기록 방식·중량 의미는 종목 항목에 보관하고 세트마다 다른 목표값을 둔다(D15·D24-D27).
- 루틴 자식과 종목 카탈로그에는 FK를 두고 Member는 ID로만 참조한다. 루틴 삭제는 일정 정리 뒤 목표·종목·루틴 순서의 hard delete이며 연쇄 삭제는 쓰지 않는다. 시작한 세션 보존은 원본 생존에 의존하지 않는다. 순서·필수 목표 조합·최소 구성은 루트가, 개별 수치 범위·정책 조합·FK는 DB도 검증한다. 인덱스는 소유자·루틴별 종목 순서·종목 ID·항목별 세트 순서 조회를 지원한다.
- 시작 구성·목표·예정일은 루틴과 일정의 이후 수정·삭제에도 남아야 한다. 완료 기록은 원본 루틴·일정에 FK를 두지 않고 출처 ID와 사본을 보존한다(정상훈, 2026-10-21 승인). 완료 기록이 원본 삭제에 연쇄 삭제되는 구조로 구현하지 않는다.
- `workout_record_exercise`는 완료 세트가 없는 건너뛴 종목도 표현한다. 일부 수행 후 건너뛰면 완료 세트는 보존하고 남은 세트만 건너뛰며 완료 세트만 수행량에 포함한다(D40). 서버에 저장할 정상 완료 세션에는 완료 세트가 하나 이상 있어야 한다.
- `workout_session.client_uuid` 유일. 같은 UUID·같은 내용은 중복 저장하지 않으며 다른 내용은 기존 기록을 유지하고 충돌을 반환한다(D45). 삭제 ID는 최소 삭제 표식으로 재전송에 의한 재생성을 막는다(D47). 삭제하면 workout_record와 종목·세트 상세를 지우고 workout_session의 UUID·소유·감사 정보·deleted_at만 유지한다. 삭제된 UUID는 재생성하지 않는다. 개인정보 보존 기간은 별도 정책이다.
- 카탈로그에는 종목별 기록 방식과 일반·추가·보조 중량 의미가 필요하다(D24~D26). 위 `exercise`의 현재 구현 필드와 구분하며 정확한 저장·응답 형식은 후속 작업에서 검토한다. 수치 범위는 요구사항 D27을 따른다.
- 완료 저장 네 테이블은 S15P31E101-115의 승인 설계를 반영한다. START와 PERFORMED로 원래 구성과 종료 당시 구성을 분리한다. 상태·수치 범위는 CHECK로 보조하고 완료 세트 최소 하나·종료 시각·내용 비교는 도메인 객체가 검증한다. 귀속일은 저장하지 않는다. 시각은 공통 Asia/Seoul·LocalDateTime·DATETIME(6)을 따른다.
- `workout_session.created_at`은 서버에 처음 저장한 시각이고 재전송으로 바뀌지 않는다. Coaching 주간 운동 판정은 이 값이 그 주 안(다음 월요일 00:00 전)인 기록만 자동 인정한다(정책 1장 8, S15P31E101-259). 그래서 JVM 시간대에 맡기지 않고 저장 서비스의 한국 시간 시계 값을 넣는다. 스키마 규칙 3장의 `@CreationTimestamp` 대신 entity가 직접 채우는 예외다.
- 회원이 탈퇴하면(`MemberWithdrawn`) 그 회원의 `routine_schedule` → `workout_record_set` → `workout_record_exercise` → `workout_record` → `workout_session` → `routine_set_target` → `routine_exercise` → `routine` → `ai_routine_recommendation_job` → `ai_routine_recommendation` → `workout_member_lock`을 한 트랜잭션에서 물리 삭제한다. 시작할 때 `workout_member_lock`을 먼저 잠가 진행 중인 기록 저장이 끝나기를 기다린다. `workout_session`은 `deleted_at`이 있는 최소 표식 행까지 지우므로, 위의 "삭제된 UUID는 재생성하지 않는다"는 탈퇴 회원에게는 적용되지 않는다. `exercise`는 지우지 않는다. 연쇄 삭제는 쓰지 않는다(S15P31E101-284, Q-NF-04).
- 세션은 항상 폰이 업로드한다. 워치 앱은 폐기했으므로 워치 전용 테이블은 없다([ADR-0031](../adr/0031-drop-watch-app-for-widget.md)).
- `adjustment`는 루틴 조정 결정을 저장하려던 이전 초안이다. REQ-COACH-07과 루틴 조정은 폐기했다(2026-11-02, S15P31E101-444). 이 도식의 `adjustment`는 현행 구현 대상이 아니다.
- `personal_record`는 같은 종목·횟수의 기준선과 PR을 추가만 하는 이력이다(S15P31E101-562, Q-WORKOUT-18·25). 처음 보는 조합은 `BASELINE`으로 남긴다. 이전 최고 무게를 넘으면 `RECORD`로 남긴다. `(member_id, exercise_id, reps, weight_kg)` 유일 키는 동시 저장의 중복을 막는다. 이 키는 회원별 조합의 최고 무게 조회에도 쓰인다.
- `workout_member_lock`은 업무 상태를 담지 않는 회원별 저장 잠금 행이다. `member_id`는 유일하다. 기록 저장은 이 행을 먼저 잠근 뒤 UUID와 이전 최고 무게를 읽는다. 아직 없는 UUID나 PR 조합을 `FOR UPDATE`로 찾으면 빈 구간이 잠겨 다른 회원의 저장과 데드락이 나기 때문이다. 행이 없으면 저장 트랜잭션 앞의 짧은 트랜잭션에서 만든다.
- 완료 세트의 실제 무게와 횟수가 모두 있을 때만 PR을 판정한다. 한 운동의 같은 조합은 가장 무거운 세트 하나만 남긴다. 무게는 입력값을 그대로 쓰며, `achieved_at`은 선택한 세트의 완료 시각이다. `created_at`은 서버의 행 생성 시각이다. 갱신하지 않으므로 `updated_at`은 없다.
- 운동 최초 저장과 PR 저장은 같은 트랜잭션이다. 재전송·내용 충돌·소유자 불일치·삭제 표식 기록은 판정하지 않는다. 저장 응답의 `newRecords`에는 실제로 추가한 `RECORD`만 담는다. 기준선과 동시 저장의 중복은 담지 않는다. 현재 PR과 누적 횟수의 조회 API는 후속 범위다.
- `ai_routine_recommendation`은 회원이 받은 AI 루틴 추천 하나다(REQ-WORKOUT-01, D54, S15P31E101-573). 행 수가 그 주의 사용 횟수다. `(member_id, week_start_date, ordinal)` 유일 키가 같은 순번을 두 번 쓰지 못하게 한다. 순번 5까지는 무료이고, 그 위는 이용권을 하나 써야 저장한다. 그래서 CHECK는 `ordinal >= 1`만 본다(ADR-0038). 동시 요청에서 유일 키에 막힌 쪽은 순번을 다시 세어 저장한다. 설문과 AI 설명 문장은 저장하지 않고 의료 안내 여부만 저장한다. 만든 뒤 바꾸지 않으므로 `updated_at`이 없고, 탈퇴 때만 지운다. `ai_routine_recommendation_job.recommendation_id`가 이 행을 참조한다(S15P31E101-807).
- `ai_routine_recommendation_job`은 추천 받기 한 번의 작업이다(S15P31E101-807). 앱이 등록하면 행이 생기고, 워커가 claim해 AI를 부른 뒤 결과를 남긴다.
  - `(member_id, client_request_id)` 유일 키가 같은 등록을 한 번만 받는다. 응답을 못 받은 앱이 같은 키로 다시 보내면 같은 행을 돌려준다.
  - 진행 중(`PENDING`·`RUNNING`) 작업은 회원마다 하나다. 생성 열 `active_member_id`의 유일 키가 서버 대수와 관계없이 막는다.
  - 워커는 `FOR UPDATE SKIP LOCKED`로 claim하고 `lease_token`·`lease_until`을 쓴다. lease가 끝난 `RUNNING` 행은 다른 워커가 다시 claim한다(takeover). 결과 저장과 완료는 `lease_token`이 맞을 때만 한 트랜잭션에서 한다.
  - `survey`와 `weight_kg`는 워커가 실행하려고 잠시 둔다. 자유 입력에 건강 정보가 들어갈 수 있어 끝나면 NULL로 비운다. 끝난 행은 7일 뒤 지운다.
  - 성공해야 `ai_routine_recommendation` 행이 생기므로, 실패한 작업은 주 5회 횟수를 쓰지 않는다. 한도 검사는 "저장된 추천 + 진행 중 작업"으로 한다. 무료 횟수가 없으면 등록할 때 이용권을 하나 쓰고, 작업이 실패하면 돌려준다(ADR-0038).
- `ai_routine_pass`는 회원의 이용권 잔액이고 `ai_routine_pass_entry`는 그 이력이다(ADR-0038). 이력의 `(entry_type, source_id)` 유일 키가 같은 결제의 지급, 같은 작업의 사용과 환원을 한 번으로 막는다. `source_id`는 `GRANT`면 결제 주문 ID, `USE`와 `RESTORE`면 작업 ID다. 잔액은 조건부 UPDATE로만 바꾸고 0보다 작아지지 않는다. 회원이 탈퇴하면 둘 다 지운다.
- `ai_routine_recommendation.routines`의 루틴 이름은 AI가 지어서 회원의 자유 입력(수술·통증 내용 등)을 되풀이할 수 있다. 그래서 이 JSON을 개인정보로 다루고, 로그에 남기지 않으며 탈퇴 때 지운다(S15P31E101-573 리뷰). 주는 저장하는 시각(한국 시간)으로 정한다.
- `adjustment`·심박·칼로리·볼륨 칸은 기존 MVP2 초안이다. 심박은 워치와 함께 폐기했다(2026-11-02). 볼륨과 조정 계약은 이 도식으로 확정하지 않는다. 실제 운동일의 집계 기준은 Q-WORKOUT-24에서 정한다.


110은 exercise의 기록 기준 두 칸을 확장한다. 기존 미이관 비활성 행은 두 값 모두 null일 수 있으나, 등록된 운동(현재 267개)은 모두 유효한 조합을 가진다. CHECK는 두 값 모두 null 또는 무게·횟수와 일반/추가/보조, 횟수·시간과 중량 없음만 허용한다. 기본값·전체 NOT NULL·ID 변경은 없다. 두 칸은 별도 애그리거트가 아니라 종목 기록 기준 값 객체의 저장 표현이다.

## 5. Coaching

소유 D. 계획·목표·체중·리포트.

```mermaid
erDiagram
    program ||--o{ daily_goal : "derives"
    program |o--o| plan_adjustment : "opened by"

    program {
        bigint id PK
        bigint member_id "Member ID 참조, 활성 1개"
        decimal target_kcal
        decimal carb_ratio "탄·단·지 합 100"
        decimal protein_ratio
        decimal fat_ratio
        json calc_input "계산 입력 시점 값: 성별·생년월일·키·몸무게·건강 목표·활동량"
        varchar source "FORMULA, WEEKLY, MANUAL"
        json estimate "추정 상태 시점 값: 추정 소모·분산. 이전 버전은 null"
        json basis "조정 근거 시점 값: 평균 섭취·기록 수·체중 속도·추천값 등. 이전 버전은 null"
        datetime recalc_requested_at "프로필 변경 후 재계산 대기. 회원이 고르면 비운다(REQ-COACH-17)"
        date started_on
        date ended_on "재조정으로 닫히면 기록"
        datetime created_at
        datetime updated_at "버전 닫기, 재계산 대기 켜기·끄기"
    }
    plan_adjustment {
        bigint id PK
        bigint member_id "Member ID 참조"
        date week_start_date "그 주 월요일"
        varchar outcome "ADJUSTED, HELD, DISCARDED, MANUAL_KEPT"
        varchar reason "사유 코드, null 가능"
        bigint program_id "이 재조정으로 연 버전, null 가능"
        datetime created_at
    }
    daily_goal {
        bigint id PK
        bigint member_id "Member ID 참조"
        date goal_date
        decimal target_kcal
        boolean is_achieved "NULL이면 판정 전"
        datetime judged_at
        int intake_kcal "판정할 때 읽은 섭취"
        datetime created_at
        datetime updated_at "판정, 다시 계산"
    }
    weight_record {
        bigint id PK
        bigint member_id "Member ID 참조"
        date recorded_on "회원·날짜 유일(Q-COACH-15)"
        decimal weight_kg
        varchar source "MANUAL, ONBOARDING, HEALTH_CONNECT"
        datetime created_at
        datetime updated_at
    }
    weekly_workout_goal {
        bigint id PK
        bigint member_id "Member ID 참조"
        date effective_week_start_date "이 주(월요일)부터 적용. 회원·주 유일"
        int target_count "1~7"
        boolean is_first_week "처음 정한 주의 행(목표 1)"
        datetime created_at
        datetime updated_at
    }
    weekly_workout_judgment {
        bigint id PK
        bigint member_id "Member ID 참조"
        date week_start_date "판정한 주(월요일). 회원·주 유일"
        boolean is_achieved
        int counted_count "판정 때 센 인정 운동 횟수. 화면의 실시간 횟수는 주간 목표 조회가 다시 센다(S15P31E101-279)"
        int target_count "그 주의 목표"
        datetime judged_at
        datetime created_at
    }
    weekly_report {
        bigint id PK
        bigint member_id "Member ID 참조"
        date week_start_date "리포트의 주(월요일). 회원·주 유일"
        date period_start_date "기간 시작일. 온보딩한 주는 온보딩일"
        json content "식단·영양소·운동·체중 항목과 코멘트"
        datetime notified_at "도착 알림을 보낸 시각. 보내기 전은 NULL"
        datetime created_at
        datetime updated_at
    }
    last_meal_recommendation {
        bigint id PK
        bigint member_id "Member ID 참조"
        date recommendation_date "회원·날짜 유일"
        varchar status "RECOMMENDED, GOAL_MET, RETRY_PENDING, UNAVAILABLE"
        decimal target_kcal "판단 근거: 기준 칼로리"
        decimal carb_percent "판단 근거: 영양 비율(세 칸)"
        int intake_kcal "판단 근거: 섭취 칼로리"
        decimal intake_carb_g "판단 근거: 섭취 영양소(세 칸)"
        bigint food_id "Food ID 참조. RECOMMENDED일 때만"
        varchar food_name
        int grams
        decimal kcal_per_100g "음식 100g당 영양(네 칸) 시점 값"
        varchar reason
        int attempt_count
        datetime next_attempt_at "RETRY_PENDING일 때만"
        datetime notified_at
        datetime created_at
        datetime updated_at
        int refresh_count "다시 추천 사용 횟수"
        datetime refresh_requested_at "진행 표시와 작업 구분"
        varchar last_refresh_result "마지막 다시 추천 결과"
        boolean light_dinner "가벼운 저녁 여부(S15P31E101-583)"
        boolean insufficient "미달 추천 여부"
        decimal short_carb_g "목표 90%까지 모자라는 g(세 칸), 미달일 때만"
    }
    last_meal_recommendation ||--o{ last_meal_recommendation_item : "recommendation_id"
    last_meal_recommendation_item {
        bigint id PK
        bigint recommendation_id FK
        int refresh_no "배치 0, 다시 추천은 장 번호"
        int seq "조합 안의 순서"
        bigint food_id "음식의 시점 값 전체를 보관"
        varchar food_name
        int grams
        int count "달걀·업체 제품만"
        decimal kcal_per_100g
        datetime created_at
    }
    last_meal_recommendation ||--o{ last_meal_refresh_page : "recommendation_id"
    last_meal_refresh_page {
        bigint id PK
        bigint recommendation_id FK
        int refresh_no "다시 추천 사용 순번, 부모와 유일"
        decimal target_kcal "판단 근거 전체를 시점 값으로 보관"
        int intake_kcal
        bigint food_id "음식의 시점 값 전체를 보관"
        varchar food_name
        int grams
        decimal kcal_per_100g
        varchar reason
        boolean light_dinner "추천 행과 같은 조합 표시 열"
        boolean insufficient
        decimal short_carb_g
        datetime created_at
    }

```

- `program` 행 하나는 코칭 계획의 버전 하나다. 회원당 `ended_on`이 비어 있는 행은 하나이고, 새 버전을 만들 때 이전 행을 닫는다([모델 문서](./models/coaching.md) 2.2). 물리 스키마는 생성 열 `open_member_id`(`ended_on`이 비면 `member_id`)에 유일 키를 두어 이 규칙을 DB가 막는다. `calc_input`의 생년월일은 `yyyy-MM-dd` 문자열이고, 읽을 때 모르는 속성은 무시한다. 목표 칼로리와 영양 비율은 계산식이 소수 첫째 자리로 반올림하므로 `DECIMAL(7,1)`과 `DECIMAL(4,1)`이다(스키마 규칙 2장의 `DECIMAL(8,2)` 가정의 예외). `recalc_requested_at`은 열린 버전에만 두며, 프로필이 바뀌면 적고 회원이 고르거나 버전이 닫히면 비운다. 버전 닫기와 대기로 행이 갱신되므로 `updated_at`이 있다(S15P31E101-313). `estimate`와 `basis`는 조회 조건으로 쓰지 않는 버전별 시점 값이라 JSON 열이다. 두 열이 생기기 전(S15P31E101-497)의 행은 비어 있고, 첫 주간 재조정이 `calc_input`으로 출발값을 만든다([구현 기준](./weekly-target-adjustment.md) 2.3).
- `plan_adjustment(member_id, week_start_date)` 유일(S15P31E101-497). 주간 재조정은 회원·주당 한 번이고, 서버 시작 보충과 겹쳐도 이 키가 두 번째를 막는다. 실패한 재조정은 행을 남기지 않아 다음 실행 때 다시 시도한다. `program_id`는 외래 키 없이 ID만 둔다.
- `daily_goal.target_kcal`은 만들 때의 값을 보관한다. 지난 날짜와 판정된 행은 바꾸지 않고, 회원이 다시 계산을 고른 날의 판정 전 행만 새 계획 값으로 바꾼다(Q-COACH-03, REQ-COACH-17).
- `weight_record(member_id, recorded_on)` 유일. 같은 날 다시 기록하면 행을 갱신한다(Q-COACH-15). 회원의 현재 몸무게는 가장 최근 `recorded_on`의 행이다. `source`는 지금 값을 누가 정했는지를 나타낸다. `ONBOARDING`은 온보딩 시작 체중으로 서버가 만든 행이고, 회원이 그 행을 고치면 `MANUAL`이 된다. 기존 온보딩 회원의 첫 행은 데이터 마이그레이션이 온보딩 날짜로 채웠다(S15P31E101-230). `HEALTH_CONNECT`는 MVP2에서 추가한다.
- `weekly_workout_goal(member_id, effective_week_start_date)` 유일(S15P31E101-258). 목표를 바꿀 때만 행이 생기고, 어떤 주의 목표는 그 주 이하의 가장 늦은 행이다. 처음 정하면 이번 주 행(목표 1, `is_first_week`)과 다음 주 행이 함께 생기고, 그 뒤 변경은 다음 주 행만 만들거나 고친다. 이미 시작한 주의 행은 바꾸지 않아 지난 주의 목표가 남는다. 코칭 계획 버전과 다른 테이블이다(REQ-COACH-16).
- `weekly_workout_judgment(member_id, week_start_date)` 유일(S15P31E101-259). 회원·주마다 한 번만 판정하고 바꾸지 않으므로 `updated_at`을 두지 않는다. 진행 중인 주는 인정 횟수가 목표에 닿았을 때만 달성 행을 만들고, 미달성 행은 주 마감 판정(매일 00:01과 서버 시작 때)만 만든다. 즉시 판정과 주 마감이 겹치면 유일 키가 한쪽만 남기고, `WeeklyWorkoutGoalJudged`는 행을 새로 만든 트랜잭션에서만 발행한다. `counted_count`와 `target_count`는 판정 근거이며, 문의 복구는 이 행을 고치지 않는다(범위 밖).
- `daily_goal(member_id, goal_date)` 유일. 판정 결과 `DailyGoalJudged`를 날짜마다 한 번만 발행하는 근거.
- `daily_goal`의 판정 칸(S15P31E101-167): `is_achieved`가 NULL이면 판정 전이고, 판정한 뒤에는 바꾸지 않는다(Q-COACH-11). 미달성도 판정 시각이 있으므로 `achieved_at`이 아니라 `judged_at`이다. `intake_kcal`은 판정할 때 읽은 Meal 섭취이고, 자정 뒤 늦게 들어온 식사로 합계가 바뀌어도 판정 근거가 남는다. Meal 공개 조회가 정수를 주므로 `INT`다(스키마 규칙 2장 kcal `DECIMAL(8,2)`의 예외).
- `daily_goal.updated_at`(S15P31E101-321): 판정과 다시 계산으로 행이 바뀌므로 둔다(스키마 규칙 2장). 이 칸을 더하기 전에 있던 행은 판정된 행이면 `judged_at`, 아니면 `created_at`으로 맞췄다. 그 전에 다시 계산으로 바뀐 시각은 남아 있지 않다.
- `weekly_report(member_id, week_start_date)` 유일(S15P31E101-458). `content`는 만든 뒤 바꾸지 않는다. 알림을 보내면 `notified_at`을 적어 행이 바뀌므로 `updated_at`을 둔다(스키마 규칙 2장). `content`의 칸 이름과 형식은 S15P31E101-460 플랜에서 정한다([모델 문서](./models/coaching.md) 2.2 주간 리포트). 탈퇴 삭제 대상에 이 테이블을 더하는 일도 S15P31E101-460이 한다.
- `last_meal_recommendation(member_id, recommendation_date)` 유일(S15P31E101-474). 판단 근거와 추천 음식의 100g당 영양을 시점 값으로 같은 행에 둔다. 권장 양의 열량·영양소는 저장하지 않고 100g당 값과 양으로 계산한다. 다시 시도할 행은 `(status, next_attempt_at)` 인덱스로 찾는다. 다이어그램은 영양 비율, 섭취 영양소, 100g당 영양의 열을 대표 하나만 적었다.

마지막 끼니 다시 추천 장은 `last_meal_refresh_page`에 저장한다(S15P31E101-513).
기존 추천과 장의 근거·음식 열은 같은 형식이다. 장의 음식 열은 모두 필수다.
부모 추천 ID와 다시 추천 번호가 유일하다. 장은 불변이므로 갱신 시각이 없다.
장과 추천 사이에는 도메인 내부 외래 키가 있다. 탈퇴 시 장을 먼저 지운다.

마지막 끼니 조합의 음식은 `last_meal_recommendation_item`에 저장한다(S15P31E101-583).
배치 조합은 `refresh_no` 0, 다시 추천 장의 조합은 그 장의 번호다. `(recommendation_id, refresh_no, seq)`가 유일하다.
추천 행과 장의 기존 단일 음식 열은 조합의 첫 음식으로 계속 채운다. 이전 앱이 쓰는 `food` 응답을 유지하기 위한 확장이며, 열 삭제는 Android 조합 표시(S15P31E101-584) 배포 뒤 후속이다.
항목 행도 부모 추천을 외래 키로 참조한다. 탈퇴 시 항목, 장, 추천 순서로 지운다.

- 운동 소모 kcal는 저장하지 않고 조회 시점에 Workout 공개 조회 또는 이벤트 수신 값으로 계산한다 (가정, 미결).
- RAG 채팅 이력 테이블은 RAG 스토리에서 결정한다.
- 회원이 탈퇴하면(`MemberWithdrawn`) `program`, `daily_goal`, `weight_record`, `weekly_workout_goal`, `weekly_workout_judgment`, `weekly_report`(S15P31E101-460), `last_meal_recommendation`(S15P31E101-474), `last_meal_refresh_page`(S15P31E101-513), `last_meal_recommendation_item`(S15P31E101-583), `plan_adjustment`(S15P31E101-497)에서 그 회원의 행을 모두 지운다. 열 테이블 가운데 외래 키는 `last_meal_refresh_page`와 `last_meal_recommendation_item`이 부모 추천을 참조하는 둘이다. 그래서 항목과 장을 부모보다 먼저 지운다. 두 테이블에는 `member_id`가 없으므로 부모 추천 ID로 지운다. 나머지 테이블은 모두 `member_id`로 시작하는 키가 있어 삭제가 인덱스로 그 회원의 범위만 찾는다. 다만 MySQL REPEATABLE READ에서는 삭제가 그 범위의 앞뒤 간격도 잠그므로, ID가 바로 이웃한 회원의 새 행 삽입이 삭제가 커밋될 때까지 잠깐 기다릴 수 있다(Q-NF-04, S15P31E101-285, [모델 문서](./models/coaching.md) 3장).

## 6. Growth

소유: Growth 관리자([역할 분배](../roles.md)). 현행 범위는 [Growth 요구사항](../requirements/growth.md)의 꾸기, 식단 스트릭(일), 운동 스트릭(주)이다. 규칙과 근거는 [Growth 모델 문서](./models/growth.md)에 있다. 꾸기 캐릭터는 저장할 상태가 없어 테이블을 두지 않는다. 성장 기록이 있다는 것이 꾸기를 받았다는 뜻이다(REQ-GROWTH-01).

```mermaid
erDiagram
    growth_record {
        bigint id PK
        bigint member_id "Member ID 참조, 회원당 하나"
        date started_on
        int diet_streak_days "현재 식단 스트릭"
        int diet_longest_days "최장 식단 스트릭(Q-GROWTH-05)"
        date diet_last_judged_on "가장 늦은 하루 판정 날짜"
        int workout_streak_weeks "현재 운동 스트릭"
        int workout_longest_weeks
        date workout_last_week_start_date "가장 늦은 주간 판정 주 시작일"
        int version "동시 갱신 감지(낙관적 락)"
        datetime created_at
        datetime updated_at
    }
    growth_daily_judgment {
        bigint id PK
        bigint member_id "Member ID 참조"
        date goal_date "회원·날짜 유일"
        boolean is_achieved "Coaching 판정 결과(REQ-COACH-11)"
        datetime created_at "반영한 시각"
    }
    growth_weekly_judgment {
        bigint id PK
        bigint member_id "Member ID 참조"
        date week_start_date "월요일, 회원·주 유일"
        boolean is_achieved "Coaching 판정 결과(REQ-COACH-16)"
        varchar result_kind "INITIAL 일반 판정, RECOVERY 문의 복구(ADR-0029)"
        datetime created_at "처음 반영한 시각"
        datetime updated_at "마지막으로 바뀐 시각"
    }
    growth_member_lock {
        bigint id PK
        bigint member_id "Member ID 참조, 회원당 하나"
        datetime created_at
    }
```

- `growth_record(member_id)`, `growth_daily_judgment(member_id, goal_date)`, `growth_weekly_judgment(member_id, week_start_date)`, `growth_member_lock(member_id)` 유일. 같은 날짜·주의 판정 결과를 한 번만 반영하는 근거다.
- 네 테이블은 `member_id`로만 이어지며 서로 외래 키를 걸지 않는다. 성장 기록이 판정 기록을 객체로 들지 않기 때문이다(모델 문서 2.2).
- 스트릭 값은 그 회원의 판정 기록 전체로 다시 센 결과를 저장해 둔 것이다. 늦게 도착한 판정도 기록하고 다시 센다(모델 문서 규칙 5).
- 성장 기록이 아직 없는 회원의 판정 결과도 판정 기록으로 보관한다. 성장을 시작할 때 이 기록으로 스트릭을 센다(모델 문서 규칙 13).
- 하루 판정 기록은 만든 뒤 바뀌지 않으므로 `updated_at`을 두지 않는다. 식단은 같은 날짜의 최초 판정만 쓰고 재판정이 없다(Q-GROWTH-13 식단 항목).
- 주간 판정 기록은 운영이 확인한 문의 복구에 한해 **미달성에서 달성으로만** 바뀐다(ADR-0029, W15). 그래서 `updated_at`을 둔다. 달성을 취소하는 길은 없고, 이 방향 제한이 최고 기록이 줄지 않는 근거다(Q-GROWTH-05, W11). 복구는 같은 주의 행을 갱신하며 행을 더 쌓지 않는다. 뒤늦게 도착한 일반 결과가 복구를 덮지 못하는 것은 일반 경로가 그 주의 행이 이미 있으면 아무것도 바꾸지 않기 때문이다(W17). `result_kind`는 그 주의 달성이 일반 판정에서 왔는지 운영 복구에서 왔는지를 기록하는 칸이며, 이미 달성인 주에 복구가 오면 바꿀 것이 없어 `INITIAL`로 남는다.
- `growth_member_lock`은 업무 상태를 담지 않는 회원별 처리 잠금 행이다. 성장 시작과 하루·주간 판정 반영이 같은 회원에게 겹칠 때 이 행을 먼저 잠가 순서를 맞춘다. `growth_record`의 낙관적 잠금은 성장 기록이 아직 없는 순간을 보호하지 못하기 때문이다(모델 문서 3장·4장).
- 회원이 탈퇴하면(`MemberWithdrawn`) 네 테이블에서 그 회원의 행을 모두 지운다. `growth_member_lock`을 먼저 잠그고 다른 세 테이블을 지운 뒤 잠금 행을 마지막에 지운다. 탈퇴 뒤 늦게 도착한 판정은 잠금 안에서 탈퇴를 확인하고 행을 다시 만들지 않는다(Q-NF-04, S15P31E101-285, [모델 문서](./models/growth.md) 3장).
- 판정 기록 테이블에 `growth_` 접두사를 붙였다. Coaching의 하루 목표 달성 판정(`daily_goal.is_achieved`)과 이름이 헷갈리지 않게 하려는 것이다(스키마 규칙 1장 "충돌할 때만 접두사").

### MVP2 식단·운동 마일스톤 저장

식단 마일스톤 네 종류와 운동 마일스톤 네 종류의 정의, 그리고 회원의 최초 획득 사실을 저장한다(S15P31E101-298, S15P31E101-451). 첫 식사·운동 기록 연동, PR 뱃지, 기존 회원 전체 소급 실행은 별도 후속이다. 지급 자격과 날짜 정책은 [요구사항 3.1절](../requirements/growth.md)을 따른다.

```mermaid
erDiagram
    badge ||--o{ member_badge : "badge_id"

    badge {
        bigint id PK
        varchar code UK "표시명과 독립적인 종류 코드, 30자"
        varchar name "50자"
        varchar description "255자"
        varchar category "DIET 또는 WORKOUT, 30자"
        varchar condition_kind "STREAK_DAYS 또는 STREAK_WEEKS, 30자"
        int threshold "식단 3·7·30·100일, 운동 1·4·12·26주"
        datetime backfilled_at "기존 회원 확인을 마친 시각, 한국 시간. NULL이면 미확인"
        datetime created_at
        datetime updated_at
    }
    member_badge {
        bigint id PK
        bigint member_id "Member ID 참조"
        bigint badge_id FK
        datetime earned_at "서버 최초 지급 시각, 한국 시간"
        int evidence_streak_count "최초 지급 당시 최장 스트릭. 식단은 일, 운동은 주"
        datetime created_at
    }
```

- badge.code는 유일하다. 식단 네 정의(DIET_STREAK_3_DAYS, DIET_STREAK_7_DAYS, DIET_STREAK_30_DAYS, DIET_STREAK_100_DAYS)와 운동 네 정의(WORKOUT_STREAK_1_WEEKS, WORKOUT_STREAK_4_WEEKS, WORKOUT_STREAK_12_WEEKS, WORKOUT_STREAK_26_WEEKS)는 Flyway R__growth_badge_seed.sql이 관리하며 반복 적용해도 id는 유지한다.
- badge.backfilled_at은 이 정의를 기존 회원에게 확인해 지급을 마친 시각이다(S15P31E101-790). 시드가 넣은 새 정의는 이 칸이 NULL이고, 서버 시작 처리가 성장 기록이 있는 회원을 확인한 뒤 실패가 없으면 채운다. 시드의 반복 적용은 이 칸을 바꾸지 않는다. `V202611201200`은 NULL 허용 칸을 더하는 확장이므로 이전 서버 코드도 그대로 동작한다.
- member_badge(member_id, badge_id)는 유일하다. badge_id에는 도메인 내부 FK를 두고 member_id에는 타 도메인 FK를 두지 않는다. 회원별 조회·삭제는 member_id로 시작하는 유일 인덱스를 쓴다.
- 획득 사실은 지급 뒤 변경하지 않아 updated_at이 없다. earned_at은 최초 지급 시각이며 중복 전달·재달성·표시명 변경으로 바꾸지 않는다. 과거 조건 달성 날짜로 되돌리지 않는다.
- 성장 시작, 하루 판정 반영, 주간 판정 반영, 주간 문의 복구에서 최장 스트릭 이하의 미지급 단계를 모두 지급한다. 식단은 하루 판정 경로가, 운동은 주간 경로가 맡는다. 기존 회원별 잠금을 먼저 잡고 판정·스트릭·획득 행을 같은 트랜잭션에 저장한다. 지급 실패 시 신규 판정과 스트릭 변경도 함께 취소한다.
- 성장 기록이 없으면 판정만 보관한다. 성장 시작 때 보관 이력을 계산하여 지급한다. 조회 요청이나 같은 판정 재전달을 기존 회원 전체 소급 실행으로 사용하지 않는다.
- 탈퇴 시 기존 Growth 행과 member_badge를 같은 회원 잠금 안에서 삭제한다. 늦은 판정은 탈퇴 확인 뒤 행을 만들지 않는다. badge 기준 정의는 삭제하지 않으며 기존 탈퇴 재정리도 획득 행을 함께 정리한다.
- 뱃지 테이블을 만든 마이그레이션은 확장이므로 그 이전 서버 코드는 새 테이블을 몰라도 동작한다. 코드 롤백 때 획득 데이터를 삭제하지 않는다. 롤백 기간의 미지급 보충은 소급 후속 실행 절차에서 처리한다.
- 다만 `V202611021800`은 `evidence_streak_days`를 `evidence_streak_count`로 바꾸는 **비호환 변경이다**(S15P31E101-451). 이 마이그레이션을 적용한 뒤에는 코드만 되돌릴 수 없다. 이전 코드가 사라진 컬럼을 조회해 뱃지 조회와 식단 지급이 실패하기 때문이다. 획득 데이터는 그대로 남는다. 되돌려야 하면 [롤백 Runbook](../operations/runbooks/rollback.md)의 절차 B·C를 쓰거나, 앞으로 고치는 마이그레이션을 하나 더 쓴다. [스키마 규칙](./schema-rules.md) 7장의 확장·전환·수축을 따르지 않은 예외이며, 2026-11-03에 Growth 관리자 남준이 정하고 백엔드 공통 담당이 MR에서 승인한다.
- 이전 초안의 `growth_status`, `xp_log`, `daily_mission`과 경험치·레벨·외형 단계는 2026-10-12 결정으로 폐기했다(Growth 요구사항 2.1절).

## 7. Admin · ML

소유: Admin 관리자(검수 데이터)·Web 트랙 담당(관리자 UI). Spring 테이블은 검수 하나다. 데이터셋 버전·모델 버전·지표는 MLflow에 있다(ADR-0011). 규칙과 근거는 [Admin 모델 문서](./models/admin.md)에 있다.

```mermaid
erDiagram
    correction_review {
        bigint id PK
        bigint photo_recognition_id "Meal meal_photo_recognition ID 참조, 유일"
        bigint reviewer_id "Member ID 참조, ADMIN"
        varchar decision "APPROVED, REJECTED"
        varchar reject_reason "REJECTED만. PHOTO_UNUSABLE, WRONG_VALUE, NOT_FOOD, OTHER"
        datetime created_at "검수 시각"
    }
```

- 검수 대상인 예측·수정 쌍은 따로 저장하지 않는다. Meal이 사진 인식과 그것을 가리키는 식사로 조회할 때 조립한다(3장, [Meal 모델](./models/meal.md) 3장). 그래서 검수 결과는 바뀌지 않는 사진 인식의 ID를 가리킨다(S15P31E101-201).
- `photo_recognition_id` 유일. 쌍 하나에 검수 결과 하나다. 동시에 두 검수가 들어와도 한 건만 저장된다. 도메인 밖 참조라 외래 키를 두지 않는다(스키마 규칙 5장). 칸 이름은 참조 테이블 이름(`meal_photo_recognition_id`) 대신 Meal의 `meal.photo_recognition_id`와 같은 이름을 쓴다.
- 검수 결과는 만든 뒤 바꾸거나 지우지 않는다. 다시 검수하지 않는다(Q-ADMIN-05). 그래서 `updated_at`을 두지 않고, `created_at`이 검수 시각이다(스키마 규칙 3장).
- `decision`이 `APPROVED`면 `reject_reason`이 비어 있고, `REJECTED`면 반드시 있다(Q-ADMIN-04).
- `ml/datasets`는 `APPROVED`인 행의 사진 인식만 읽어 데이터셋을 만든다.

## 8. 이벤트와 테이블의 대응

이 표의 `xp_log`는 이전 초안의 쓰기 대상으로, 현행 구현에서는 제외한다. `MealCorrected`의 구독 처리는 미확정이다. 이 표의 처리 경로나 구독 주체는 이번 문서 정리에서 변경하지 않는다.

| 이벤트 | 발행 측 쓰기 | 구독 측 쓰기 |
|---|---|---|
| `MemberOnboarded` | `member.onboarded_at`, `member_profile` | `program`, `weight_record`(시작 체중) / `growth_status`. `daily_goal`은 이벤트가 아니라 그 날짜를 처음 조회할 때 만든다 |
| `MealRecorded` | `meal`, `meal_item`, (`meal_prediction`, `meal_correction`) | 없음(Coaching은 자정 판정과 오늘 요약에서 Meal 합계를 조회한다) / `xp_log`, `growth_status` |
| `MealCorrected` | 위와 같음 | 없음(검수는 관리자가 `correction_review`에) |
| `WorkoutSessionCompleted` | `workout_session`, `workout_record`, `workout_record_exercise`, `workout_record_set`(새로 저장했을 때만 발행) | `weekly_workout_judgment`(달성했을 때만). `adjustment`(경로 미결)와 Growth `xp_log`·`member_badge`는 아직 구독하지 않는다 |
| `WeightRecorded` | `weight_record` | `program`(재조정 시 새 행) |
| `DailyGoalJudged` | `daily_goal.is_achieved`·`judged_at`·`intake_kcal` | `growth_daily_judgment`, `growth_record` 식단 스트릭 |
| `WeeklyWorkoutGoalJudged` | `weekly_workout_judgment` | `growth_weekly_judgment`, `growth_record` 운동 스트릭 |
| `PaymentCompleted` | `payment_order`, `payment_ledger_entry`(결제를 확정했을 때만 발행) | `ai_routine_pass`, `ai_routine_pass_entry` |
| `MemberWithdrawn` | `member.status`·`deactivated_at`(닉네임·온보딩 시각 비움), `member_profile`·`social_account` 삭제 | Meal: `meal_photo_recognition`·사진 `meal`의 `member_id`를 null로, 사진 없는 `meal`·`meal_item` 삭제(3장). Workout: 운동 기록·루틴·일정 삭제(4장). Coaching: `program`·`daily_goal`·`weight_record`·`weekly_workout_goal`·`weekly_workout_judgment` 삭제(5장). Growth: 네 테이블 삭제(6장) |

### Payment 테이블

소유 Payment. 이용권 결제의 주문, 원장, 불일치다([ADR-0038](../adr/0038-payment-order-state-and-reconciliation.md)).

```mermaid
erDiagram
    payment_order ||--o| payment_ledger_entry : "확정되면 한 행"

    payment_order {
        bigint id PK
        varchar order_no "결제사에 보내는 주문번호. 유일"
        bigint member_id "Member ID 참조"
        char client_request_id "화면이 만든 요청 ID. 회원마다 유일"
        varchar product_code "주문할 때의 상품"
        int quantity "주문할 때의 이용권 수"
        bigint amount "주문할 때의 가격(원)"
        varchar status "READY, CONFIRMING, UNKNOWN, PAID, FAILED"
        varchar payment_key "결제사의 결제 키. 유일"
        datetime confirm_requested_at "처음 승인을 부른 시각"
        datetime next_check_at "다음에 확인할 시각"
        int check_count
        varchar failure_code
        datetime approved_at
        datetime created_at
        datetime updated_at
    }
    payment_ledger_entry {
        bigint id PK
        bigint payment_order_id FK "유일"
        varchar order_no
        varchar payment_key
        varchar transaction_key "결제사의 거래 키. 유일"
        bigint amount
        datetime approved_at
        datetime created_at
    }
    payment_reconciliation_issue {
        bigint id PK
        varchar issue_type "거래 키와 함께 유일"
        varchar transaction_key
        varchar order_no
        bigint provider_amount
        bigint ledger_amount
        datetime detected_at
        datetime resolved_at "자동으로 맞췄으면 그 시각"
        datetime created_at
        datetime updated_at
    }
```

- 주문 상태는 조건부 UPDATE로만 바꾼다. `PAID`로 바꾼 트랜잭션이 원장 한 행과 지급 이벤트의 발행 기록을 함께 저장한다.
- `payment_ledger_entry`는 추가만 한다. 고치거나 지우지 않는다. 그래서 `updated_at`이 없다.
- 주문번호, 결제 키, 거래 키는 대소문자를 구분한다. 그래서 이 칸만 `utf8mb4_bin`이다.
- 회원이 탈퇴해도 세 테이블은 지우지 않는다. 거래 기록을 보관해야 하기 때문이다. 결제사에는 회원 ID를 보내지 않는다.

### 공통 테이블

어느 컨텍스트에도 속하지 않는 테이블이다. 백엔드 공통 담당이 소유한다.

| 테이블 | 용도 | 비고 |
|---|---|---|
| `shedlock` | 정해진 시각 작업의 잠금. 작업 이름(`name`)당 한 행이고, 서버 여러 대 중 한 대만 그 작업을 돌린다(S15P31E101-509) | ShedLock이 칸을 정해서 스키마 규칙의 예외다. 기본 키가 `id`가 아니라 `name`이다. `lock_until`·`locked_at`은 DB 시계의 UTC 값이다. 잠금을 손으로 풀 때는 행을 지우지 않고 `lock_until`을 과거로 바꾼다 |
| `event_publication` | 유실되면 안 되는 도메인 이벤트의 발행 기록. 이벤트를 듣는 핸들러마다 한 행이고, 발행한 쪽의 저장과 함께 커밋된다. 처리되지 않은 행은 릴레이가 다시 전달한다([ADR-0035](../adr/0035-durable-domain-event-publication.md), S15P31E101-792) | 처리된 행은 처리한 지 7일 뒤에 지운다. 멈춘 행(`next_attempt_at`이 NULL이고 처리되지 않은 행)은 사람이 볼 때까지 남는다. 탈퇴한 회원의 처리된 행과 멈춘 행은 예외로, 매일 04:00 배치가 지운다(REQ-NF-09). `created_at`은 DB 기본값이 아니라 앱 시계(한국 시간)로 넣는다 |

## 9. 미결

| 항목 | 결정자 | 기한 |
|---|---|---|
| 식별자 타입(BIGINT 자동 증가 vs UUID). 전 테이블 규약이라 ADR 대상 | 백엔드 공통 | 기한 지남(1주차). 재지정 필요 |
| 도메인 간 DB 외래 키 선언 여부 | 백엔드 공통 | 기한 지남(1주차). 재지정 필요 |
| 신체 정보 항목(활동량 포함 여부) | Member·Coaching 관리자 | 결정: 활동량 5단계를 온보딩 필수 항목으로 받는다(Q-MEMBER-04, 2026-10-19) |
| 운동 소모 kcal 저장 위치 | Coaching·Workout 관리자 | MVP2 이전 |
| `adjustment` 저장 주체와 전달 경로 | Coaching·Workout 관리자 | MVP2 이전 |
| Food DB 출처와 적재 | Meal 관리자·AI·ML 트랙 | 출처는 Q-MEAL-05, 적재는 Flyway 반복 마이그레이션으로 구현(S15P31E101-77). 적재 범위는 함께 검토 |

## 10. 변경 절차

1. 이 문서를 먼저 고친다(해당 도메인 절). 다른 컨텍스트가 참조하는 ID·이벤트가 바뀌면 그 컨텍스트 관리자를 리뷰어로 넣는다.
2. 같은 MR에서 마이그레이션 파일과 entity를 바꾼다([스키마 규칙 7장](./schema-rules.md)).
3. backend 영역 엄격 판정(트리거 1)이다. 마이그레이션 파일이 있으므로 백엔드 공통 담당 승인 후 병합한다.

## 11. 폰 Room (범위만)

- Workout의 기존 Room은 세션·세트·업로드 상태(`pending_upload`)를 두고 `client_uuid`를 서버와 공유한다. 오프라인 기록은 운동만 지원한다. ADR-0003의 제한을 [ADR-0014](../adr/0014-offline-meal-and-current-product-scope.md)가 한때 식단 촬영까지 넓혔지만 [ADR-0023](../adr/0023-phone-offline-write-workout-only.md)이 다시 운동으로 한정했고, 식사는 기기에 보관하지 않는다.
- 위 문장의 세션·세트·업로드 상태는 구현할 범위다. 현재 폰의 세션 엔티티는 식별자·시작 시각·업로드 상태만 있는 자리표시이며 세트 보존은 아직 구현되지 않았다.
- 2026-10-19 결정으로 폰에 전체 카탈로그의 이름·부위·장비, 전체 루틴과 앞으로의 일정도 읽기 사본으로 보관한다. 루틴·일정 쓰기는 온라인에서만 하고 오프라인에서는 세션의 수행 내용을 바꾼다. 다른 도메인의 오프라인 쓰기를 넓히는 결정은 아니다.
- 진행 중 세션의 시작 구성·세트별 목표·실제 수행값·건너뜀·진행 위치·휴식 종료 시각을 기기 재시작 뒤에도 복구해야 한다. 저장할 객체·테이블·트랜잭션과 스키마 버전은 Android 공통 담당과 후속 구현에서 정한다. 위 서버 도식이 Room의 물리 스키마는 아니다.
- 워치 Room은 워치 앱 폐기로 두지 않는다(2026-11-02, [ADR-0031](../adr/0031-drop-watch-app-for-widget.md)). 모듈 제거는 S15P31E101-350에서 진행한다.
- 스키마 내보내기, 버전 규칙, 마이그레이션 테스트 방식은 [android/core/AGENTS.md 5장](../../android/core/AGENTS.md)에 정했다(S15P31E101-164).
