# 물리 스키마 규칙과 마이그레이션 정책

| 항목 | 값 |
|---|---|
| 상태 | 초안 (제안). 백엔드 공통 담당 확정 전 |
| 소유 | 백엔드 공통 담당 |
| 범위 | MySQL 8.4 업무 DB. 쓰기는 Spring만(ADR-0011). 폰 Room은 Android 공통 담당이 별도로 정한다 |
| 관련 | [논리 ERD](./erd.md), [기획서 9장](../renewal/plan.md), [ADR-0007](../adr/0007-backend-feature-package.md), [역할 분배](../roles.md), [Git 컨벤션](../../convention/git-convention.md), `backend/src/main/resources/application.yml` |

`(가정)`은 백엔드 공통 담당이 확정하기 전의 초안값이다. 식별자 타입처럼 전 테이블에 걸치는 규약은 ADR로도 남긴다(ADR README "무엇을 ADR로 남기나").

## 1. 명명

| 대상 | 규칙 | 예 |
|---|---|---|
| 테이블 | snake_case 단수. 도메인 접두사는 ADR에 이미 쓴 이름(`meal_prediction`, `member_device`)을 따르고, 그 밖에는 충돌할 때만 붙인다 | `meal`, `workout_session`, `daily_goal` |
| 컬럼 | snake_case | `target_kcal`, `eaten_at` |
| 기본 키 | `id` | |
| 참조 | `{참조 테이블}_id`. 도메인 밖 참조도 같은 이름 | `member_id`, `routine_id` |
| 불리언 | `is_` 접두사. 상태는 불리언 대신 `status` 문자열 | `is_changed`, `status` |
| 시각 | `_at` 접미사 | `created_at`, `uploaded_at` |
| 날짜 | `_date` 또는 `_on` 접미사 | `goal_date`, `started_on` |
| 단위가 있는 수치 | 단위를 이름에 넣는다 | `weight_kg`, `height_cm`, `total_kcal`, `rest_seconds` |
| 인덱스 | `idx_{테이블}_{컬럼들}` | `idx_meal_member_id_eaten_at` |
| 유일 제약 | `uk_{테이블}_{컬럼들}` | `uk_daily_goal_member_id_goal_date` |
| 외래 키 | `fk_{테이블}_{참조 테이블}` | `fk_meal_item_meal` |
| 열거 값 | 대문자 SNAKE_CASE 문자열. MySQL `ENUM` 타입은 쓰지 않는다 (가정) | `PHOTO`, `VOLUME_UP` |

## 2. 타입

| 뜻 | 물리 타입 (가정) | 비고 |
|---|---|---|
| 식별자 | `BIGINT UNSIGNED AUTO_INCREMENT` | 미결. UUID와 비교해 백엔드 공통 담당이 정하고 ADR로 남긴다(1주차 기한 지남) |
| 클라이언트 생성 키 | `CHAR(36)` | `workout_session.client_uuid`, `ai_routine_recommendation_job.client_request_id`. 서버 PK와 별도 |
| 시각 | `DATETIME(6)` | JVM·MySQL 세션·`serverTimezone` 모두 Asia/Seoul(`application.yml`). UTC 저장으로 바꿀지 미결 |
| 날짜 | `DATE` | Asia/Seoul 기준 날짜 |
| 열거 | `VARCHAR(30)` | Java enum 이름 그대로 |
| 짧은 문자열 | `VARCHAR(50)` 이름류, `VARCHAR(255)` 경로·토큰 | 길이는 용도별 상한을 정해 적는다 |
| 긴 문자열 | `TEXT` | 사유·코멘트 |
| 구조화 데이터 | `JSON` | 모델 출력 원본, 리포트 본문. 조회 조건으로 쓰지 않는다 |
| 영양·무게 | `DECIMAL(8,2)` | kcal, g, kg. 부동소수점을 쓰지 않는다 |
| 횟수·점수 | `INT` | reps, xp, streak |
| 불리언 | `TINYINT(1)` | JPA `boolean` |
| 문자 집합 | `utf8mb4`, `utf8mb4_0900_ai_ci` | 이모지·한글 |

## 3. 공통 컬럼

- 모든 테이블에 `created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)`. 갱신되는 테이블에 `updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6)`. 마이그레이션으로 넣는 행(기준 데이터 등)은 이 기본값으로 채워진다.
- JPA로 저장하는 entity는 같은 칸을 `@CreationTimestamp`(`@Column(updatable = false)`)와 `@UpdateTimestamp`로 채운다. 타입은 `LocalDateTime`이다. 앱이 읽기만 하는 entity는 이 칸을 매핑하지 않아도 된다. 공통 상위 클래스(`BaseEntity`)는 두지 않는다(팀 합의, 2026-10-15). 예외: `workout_session.created_at`은 주간 운동 판정의 근거(서버 처음 저장 시각, 한국 시간)라 JVM 시간대에 맡기지 않고 엔티티가 서비스의 한국 시간 시계 값을 직접 넣는다(S15P31E101-259). `event_publication.created_at`도 같은 예외로, 앱의 발행 기록 시계(한국 시간) 값을 직접 넣는다([ADR-0035](../adr/0035-durable-domain-event-publication.md)). `ai_routine_recommendation_job.created_at`도 같은 예외로, 서비스의 한국 시간 시계 값을 직접 넣는다. 워커가 가장 오래 기다린 작업의 대기 시간 지표를 이 값과 같은 시계의 현재 시각으로 계산하기 때문이다. 이 테이블의 `updated_at`은 entity에 매핑하지 않고 DB 기본값과 `ON UPDATE`로만 채운다. 상태 전이를 JPA가 아닌 SQL UPDATE로 하기 때문이다(S15P31E101-807).
- 로그·이력 테이블(`xp_log`, `meal_prediction`)은 `updated_at`을 두지 않는다. `weight_record`는 회원이 그날 체중을 고칠 수 있어(Q-COACH-15) `updated_at`을 둔다.
- soft delete가 필요한 테이블에만 `deleted_at DATETIME(6) NULL`. 요구사항이 요구하지 않으면 두지 않는다. 현재 대상은 `meal`과 `workout_session`(삭제 표식)이다. 운동 기록은 삭제 시 상세·종목·세트를 지우고 UUID·회원 식별 행을 유지하여 재전송 복구를 막는다(D47).

## 4. 제약과 인덱스

- 컬럼은 `NOT NULL` 기본. null 허용은 뜻이 있을 때만(`onboarded_at`이 null = 온보딩 전).
- 멱등 키는 유일 제약으로 강제한다. 애플리케이션 검사만으로 두지 않는다.
  - `uk_social_account_provider_provider_user_id`
  - `uk_member_device_install_id`, `uk_member_device_fcm_token`
  - `uk_workout_session_client_uuid`
  - `uk_daily_goal_member_id_goal_date`
  - `uk_weight_record_member_id_recorded_on`
  - `uk_weekly_workout_goal_member_id_effective_week_start_date`
  - `uk_weekly_workout_judgment_member_id_week_start_date`
  - `uk_plan_adjustment_member_id_week_start_date`
  - `uk_weekly_report_member_id_week_start_date`
  - `uk_last_meal_recommendation_member_id_recommendation_date`
  - `uk_last_meal_refresh_page_recommendation_id_refresh_no`
  - `uk_last_meal_item_recommendation_refresh_seq`(예외: 규칙대로 쓰면 65자로 MySQL 64자 제한을 넘어 줄였다. S15P31E101-583)
  - `uk_xp_log_source_type_source_id`
  - `uk_member_badge_member_id_badge_id`
  - `uk_member_notification_member_id_notification_key`
  - `uk_correction_review_photo_recognition_id`
  - `uk_ai_routine_recommendation_job_member_id_client_request_id`
  - `uk_payment_order_order_no`, `uk_payment_order_payment_key`, `uk_payment_order_member_id_client_request_id`
  - `uk_payment_ledger_entry_payment_order_id`, `uk_payment_ledger_entry_transaction_key`
  - `uk_payment_reconciliation_issue_issue_type_transaction_key`
  - `uk_ai_routine_pass_entry_entry_type_source_id`
- 조회 패턴에 맞는 인덱스를 함께 만든다. 최소: `(member_id, eaten_at)`, `(member_id, started_at)`, `(member_id, goal_date)`. 체중 기록의 회원별 조회는 유일 키 `(member_id, recorded_on)`이 맡는다.
- 외래 키는 5장 규칙을 따른다.

## 5. 도메인 경계와 외래 키 (가정)

- **도메인 안** 관계는 DB 외래 키를 선언한다(`meal_item → meal`, `workout_set → workout_session`).
- **도메인 밖** 참조(`member_id`, `photo_recognition_id`)는 외래 키를 선언하지 않고 ID 값만 둔다. 이유: 도메인별 마이그레이션이 서로를 기다리지 않고, 테이블 소유가 패키지 소유와 일치하며, 타 도메인 테이블을 알지 않아도 된다. 무결성은 애플리케이션과 이벤트 멱등 처리로 지킨다.
- `ON DELETE CASCADE`는 쓰지 않는다. 삭제는 소프트 또는 서비스가 순서대로 한다.

## 6. JPA

- `spring.jpa.hibernate.ddl-auto=none`(`application.yml`). Hibernate가 스키마를 만들거나 고치지 않는다.
- CI에 `validate` 단계를 둬 entity와 마이그레이션 결과가 어긋나면 빌드가 실패하게 한다 (가정, 인프라 담당·백엔드 공통 담당).
- entity는 테이블 하나에 하나. 도메인 밖 ID는 `Long memberId`처럼 값으로만 둔다(ERD 1장).
- `@Enumerated(EnumType.STRING)`만 쓴다. ORDINAL 금지.
- 테스트는 H2 MySQL 호환 모드(`src/test/resources/application.yml`)에서 돈다. MySQL 전용 문법(`JSON` 함수 등)은 쿼리에 쓰지 않거나 테스트에서 분리한다.

## 7. 마이그레이션 정책

| 항목 | 규칙 |
|---|---|
| 도구 | **Flyway**([ADR-0017](../adr/0017-flyway-schema-migration.md)). backend 기동 시 자동 적용. 테스트(H2)에서는 끄고 entity로 스키마를 만든다 |
| 위치 | `backend/src/main/resources/db/migration/` |
| 파일 이름 | `V{yyyyMMddHHmm}__{domain}_{description}.sql`. 예 `V202610071030__meal_create_meal_tables.sql`. 번호 대신 시각을 쓰는 이유: 6명이 병렬 브랜치에서 마이그레이션을 만들어도 번호가 충돌하지 않는다 |
| 한 파일 | 한 도메인, 한 목적. 여러 도메인 테이블을 한 파일에 섞지 않는다 |
| 적용 순서 | 병합 순서와 파일 시각이 어긋날 수 있으므로 Flyway `out-of-order`를 켠다. 그래서 한 파일은 다른 도메인 파일이 먼저 적용되었다고 전제하지 않는다. 같은 도메인 안에서 선행이 필요하면 같은 MR이나 뒤 시각으로 둔다 |
| 적용 시점 | backend 기동 시 자동 적용. 적용 실패는 기동 실패다 |
| 수정 금지 | `main`에 병합된 마이그레이션은 고치지 않는다. 바꾸려면 새 파일을 만든다. 로컬에서만 적용한 파일은 고쳐도 되지만 DB를 다시 만든다 |
| 하위 호환 | 데모 사이에 롤백할 수 있도록 **확장 → 전환 → 수축** 순서로 나눈다. 컬럼 삭제·이름 변경·NOT NULL 추가는 코드가 새 컬럼으로 옮겨간 다음 MR에서 한다 |
| 롤백 | Undo 마이그레이션을 쓰지 않는다. 앞으로 고치는 마이그레이션(forward fix)이 원칙이고, DB 백업 복원은 마지막 수단이다([롤백 Runbook](../operations/runbooks/rollback.md)) |
| 데이터 이관 | 스키마 변경과 데이터 변경(UPDATE)을 같은 파일에 섞지 않는다. 데이터 변경은 `R__` 또는 별도 `V` 파일로 두고 멱등하게 쓴다 |
| 초기 데이터 | `exercise`, `food`, `badge` 같은 기준 데이터도 Flyway 마이그레이션으로 넣는다(팀 합의, 2026-10-15). 데이터를 고쳐 가며 쓰는 기준 데이터는 `R__{domain}_{description}.sql` 반복 마이그레이션 하나에 두고, 원본 키 기준 `INSERT … ON DUPLICATE KEY UPDATE`로 멱등하게 쓴다. 테이블을 만드는 `V` 파일과 섞지 않는다. 예: `R__workout_exercise_seed.sql` |
| 브랜치 | 업무 항목 하나의 브랜치에 폰·백엔드·마이그레이션을 함께 둔다(Git 컨벤션 1장, ADR-0024). 마이그레이션만 따로 선행하지 않는다. 단, 여러 스토리가 동시에 기다리는 테이블은 선행 작업으로 분리할 수 있다(루트 `AGENTS.md` 3장) |
| 리뷰 | 마이그레이션 파일이 있는 MR은 backend 엄격 판정이고 백엔드 공통 담당 승인이 필요하다. ERD가 같은 MR에서 갱신돼야 한다 |

## 8. 변경 절차

음식 목록은 원본 CSV를 저장소에 포함하지 않는다(S15P31E101-246). 전처리 스크립트가 생성한 `R__meal_food_seed.sql`을
손대지 않고 `db/migration/`에 커밋하며, 다른 기준 데이터와 같이 7장 초기 데이터 규칙을 따른다(S15P31E101-329). 같은 식품코드의 ID를 유지하고
해당 적재 출처에서 사라진 행만 비활성화하며, 하나의 DML 트랜잭션과 적재 전용 잠금을 사용한다.
생성과 실패 복구는 [실행 절차](../../scripts/food_catalog/README.md)를 따른다.

1. [ERD](./erd.md) 해당 절을 고친다. 도메인 밖 ID나 이벤트 페이로드가 바뀌면 상대 도메인 소유자를 리뷰어로 넣는다.
2. 마이그레이션 파일을 만들고 로컬 MySQL(compose)에서 깨끗한 DB와 기존 DB 양쪽에 적용해 본다.
3. entity를 맞춘다. 테스트(H2)와 `./gradlew build`가 통과해야 한다.
4. MR 본문에 "DB 변경" 영향과 롤백 방법(하위 호환 여부)을 적는다([MR 템플릿](../../.gitlab/merge_request_templates/Default.md) `영향 범위`).

## 9. 미결

| 항목 | 결정자 | 기한 |
|---|---|---|
| 마이그레이션 도구(Flyway / Liquibase) | 백엔드 공통 | 결정: Flyway([ADR-0017](../adr/0017-flyway-schema-migration.md), 2026-10-15) |
| 식별자 타입. ADR로 기록 | 백엔드 공통 | 기한 지남(1주차). 재지정 필요 |
| 시각 저장 기준(Asia/Seoul 유지 / UTC 저장) | 백엔드 공통 | 기한 지남(1주차). 재지정 필요 |
| 도메인 간 외래 키 미선언 원칙 | 백엔드 공통 | 1주차 |
| CI `validate` 단계 | 인프라·백엔드 공통 | CI 구성 시 |
| 기준 데이터(운동·음식·뱃지) 적재 방식 | Meal·Workout·Growth 관리자 | 2주차. Flyway 마이그레이션으로 결정(7장 "초기 데이터", 팀 합의 2026-10-15) |

## 마지막 끼니 다시 추천의 확장

`V202611041200__coaching_create_last_meal_refresh_page.sql`은 기존 추천에 횟수와 요청 상태를 더한다.
`refresh_count`는 기본 0이다. `refresh_requested_at`과 `last_refresh_result`는 처음에 null이다.
기존 배치 음식과 근거는 옮기지 않는다. 이전 서버도 기존 열로 동작할 수 있는 확장이다.
새 장의 근거 열은 기존 추천과 같다. 음식 열은 모두 NOT NULL이다.
`recommendation_id`는 1장의 `{참조 테이블}_id` 규칙의 예외다. 부모 추천의 하위 장이라는 관계에 맞춰 이름을 줄였다.
근거는 승인된 플랜 S15P31E101-513의 D1이다. 도메인 내부 관계이므로 외래 키를 둔다.
외래 키 이름은 `fk_last_meal_refresh_page_last_meal_recommendation`이다. 삭제 시 cascade를 쓰지 않는다.
회원 탈퇴 시 장을 먼저 지운다. 유일 키의 첫 열로 부모별 장 조회와 삭제를 수행한다.
장은 바꾸지 않으므로 `updated_at`이 없다. 코드 롤백 시 추가한 열과 장 데이터는 남긴다.

## 마지막 끼니 조합 추천의 확장

`V202611091500__coaching_create_last_meal_recommendation_item.sql`은 조합 항목 테이블을 만들고, 추천과 장에 `light_dinner`, `insufficient`, `short_carb_g`, `short_protein_g`, `short_fat_g`를 더한다(S15P31E101-583).
새 불리언 열은 기본 FALSE이고 미달 g 열은 null을 허용한다. 기존 단일 음식 열은 그대로 두고 첫 음식으로 채운다. 이전 서버와 이전 앱이 그대로 동작하는 확장이다.
`recommendation_id`는 장과 같은 이유로 `{참조 테이블}_id` 규칙의 예외다. 외래 키 이름은 `fk_last_meal_recommendation_item_last_meal_recommendation`이고 cascade를 쓰지 않는다.
항목은 바꾸지 않으므로 `updated_at`이 없다. 단일 음식 열 삭제는 Android 조합 표시 배포 뒤 별도 수축 마이그레이션에서 한다.
