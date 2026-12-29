# 서비스 불변식 목록

불변식은 서비스가 어떤 순서로 요청을 받아도 절대 깨지면 안 되는 규칙이다. main c6372fa의 코드, DB 스키마, 설계 문서에서 85개를 뽑았다.
입력값 하나만 보면 되는 검사(예: 키는 100cm 이상)는 세지 않았다. 외래 키만으로 지켜지는 참조도 세지 않았다. 이 목록은 AI가 뽑은 것이라 빠진 규칙이 있을 수 있다.

| 지키는 곳 | 개수 | 뜻 |
|---|---|---|
| DB 제약 | 26 | 유일 키나 CHECK 하나가 막는다. 어떤 순서에서도 깨진 행이 저장되지 않는다 |
| 한 저장 안의 코드 | 14 | 저장 한 번의 코드 검사가 지킨다. 요청 순서와 관계없다 |
| 여러 요청의 순서 | 45 | 요청이 겹치거나 서버가 중간에 꺼지면 깨질 수 있다. 순서를 바꿔 가며 확인해야 한다 |

## 요구사항과 대조한 결과

2026-12-29에 AI가 85개를 `docs/requirements/`와 `docs/design/`의 문서와 하나씩 대조했다. 사람의 확인은 아직 받지 않았다. 아래 표의 "근거" 칸이 대조한 곳이다.

| 근거 | 개수 | 뜻 |
|---|---|---|
| REQ | 66 | 요구사항에 근거가 있다 |
| 설계 | 17 | 요구사항에는 없고 설계 문서나 ADR에 있다. 주로 구현 방식에서 나온 규칙이다 |
| 코드 | 1 | 문서에 적힌 곳을 찾지 못했다(P7) |
| 미정 | 1 | 정책을 아직 정하지 않았다(P13, Q-PAY-02) |

### 요구사항과 달라서 문장을 고친 규칙 3개

| ID | 처음 문장의 문제 | 검사 코드 |
|---|---|---|
| C6 | 회원이 "다시 계산하지 않기"를 고르면 옛 프로필의 계획이 정상으로 남는다(REQ-COACH-17). 처음 문장은 이것도 위반으로 봤다 | 이 선택을 구분하지 못한다. 고쳐야 한다. 이미 찾은 C6 위반에는 이 선택이 없어 결과는 그대로다 |
| C18 | 추천할 음식이 없어도 횟수를 쓴다(REQ-COACH-08). 그래서 추천 장 수가 쓴 횟수보다 적을 수 있다 | 이미 고친 문장대로 검사한다 |
| G7 | 스트릭이 끊기거나 식사를 지워도 받은 뱃지는 남는다(REQ-GROWTH-08) | 이미 고친 문장대로 검사한다. 다만 누적 볼륨 뱃지를 받았는지는 보지 않는다 |

### 요구사항이나 설계에는 있는데 목록에 없던 규칙 14개

아직 검사하지 않았다. 그래서 85개라는 수는 끝이 아니다.

| 규칙 | 근거 |
|---|---|
| 하루 판정은 그날 식사 합계가 목표의 90% 이상 110% 이하인지와 같다 | REQ-COACH-11 |
| 주간 인정 횟수는 원래 운동 기록에서 다시 센 값과 같다(세트 40% 이상, 하루 2회까지, 그 주에 저장) | REQ-COACH-16 |
| 하루나 한 주가 끝나면 목표가 있는 회원의 판정이 빠지지 않는다 | REQ-COACH-11, REQ-COACH-16 |
| 하루 합계는 지우지 않은 식사 항목의 합과 같다 | REQ-MEAL-08 |
| 지난 날짜의 식사는 새로 생기거나 바뀌거나 지워지지 않는다 | REQ-MEAL-09 |
| 식사를 고쳐도 처음 인식 결과는 그대로이고, 시간 초과 뒤의 결과는 반영되지 않는다 | REQ-MEAL-02, REQ-MEAL-04 |
| 주간 리포트는 만든 뒤 바뀌지 않는다 | REQ-COACH-09 |
| 끼니 추천은 만든 뒤 바뀌지 않는다 | 설계 coaching |
| 직접 수정한 목표는 주간 재조정이 바꾸지 않는다 | REQ-COACH-14 |
| 받은 뱃지는 사라지지 않는다 | REQ-GROWTH-08 |
| 검수 결과는 바뀌지 않는다 | Q-ADMIN-05 |
| 식사한 날짜가 지난 식사만 검수한다 | Q-ADMIN-15 |
| 회원은 다른 회원의 기록을 보거나 바꿀 수 없다 | REQ-NF-02 |
| 탈퇴한 회원의 사진 식사와 인식 결과는 회원 번호 없이 남는다 | REQ-NF-09 |

처음 두 규칙이 특히 중요하다. 지금의 스트릭 검사(G4)는 판정 기록에서 스트릭을 다시 센다. 그래서 판정 자체가 틀리면 잡지 못한다.

## 결제·이용권 (13개)

| ID | 절대 깨지면 안 되는 규칙 | 지키는 곳 | 지키는 장치 | 근거 |
|---|---|---|---|---|
| P1 | 같은 등록 키로 만든 주문은 하나다 | DB 제약 | uk_payment_order_member_id_client_request_id | REQ-PAY-02 |
| P2 | PAID 주문마다 원장이 정확히 한 줄 있고, 원장이 있으면 그 주문은 PAID다 | 여러 요청의 순서 | 조건부 UPDATE, uk_payment_ledger_entry_payment_order_id | REQ-PAY-02 |
| P3 | 주문 금액, 원장 금액, 결제사 승인 금액이 같다 | 한 저장 안의 코드 | PaymentSettlementService.proves | REQ-PAY-01 |
| P4 | PAID 주문의 이용권은 정확히 한 번 지급된다 (탈퇴 회원 제외) | 여러 요청의 순서 | 발행 기록, uk_ai_routine_pass_entry_entry_type_source_id | REQ-PAY-02 |
| P5 | 지급된 이용권에는 PAID 주문이 있다 | 여러 요청의 순서 | 확정과 이벤트가 한 트랜잭션 | REQ-PAY-01 |
| P6 | 결제사가 승인한 돈은 결국 PAID가 되거나 불일치 기록으로 남는다 | 여러 요청의 순서 | 복구, 대사 | REQ-PAY-02 |
| P7 | PAID 주문은 다른 상태로 돌아가지 않는다 | 여러 요청의 순서 | 조건부 UPDATE의 from 상태 | 코드 |
| P8 | 결과를 모르는 주문에는 다음 확인 시각이 있다 | 여러 요청의 순서 | claimConfirm, markUnknown | REQ-PAY-02 |
| P9 | 이용권 잔액 = 지급 - 사용 + 복구 | 여러 요청의 순서 | 이력과 잔액을 한 트랜잭션에서 씀 | REQ-WORKOUT-01 |
| P10 | 이용권 잔액은 0보다 작지 않다 | DB 제약 | ck_ai_routine_pass_balance | REQ-WORKOUT-01 |
| P11 | 복구는 사용한 작업에만, 작업마다 한 번 있다 | 여러 요청의 순서 | uk_ai_routine_pass_entry_entry_type_source_id | REQ-WORKOUT-01 |
| P12 | 실패로 끝난 추천 작업이 쓴 이용권은 돌아온다 | 여러 요청의 순서 | 실패와 복구를 한 트랜잭션에서 씀 | REQ-WORKOUT-01 |
| P13 | 탈퇴 회원에게서 승인된 돈은 환불 대상으로 남는다 | 여러 요청의 순서 | 정책 미확정(Q-PAY-02) | 미정 Q-PAY-02 |

## AI 루틴 추천 (6개)

| ID | 절대 깨지면 안 되는 규칙 | 지키는 곳 | 지키는 장치 | 근거 |
|---|---|---|---|---|
| R1 | 회원마다 진행 중인 추천 작업은 하나다 | DB 제약 | uk_ai_routine_recommendation_job_active_member_id | 설계 erd |
| R2 | 같은 등록 키로 만든 작업은 하나다 | DB 제약 | uk_ai_routine_recommendation_job_member_id_client_request_id | 설계 erd |
| R3 | 한 주의 추천은 무료 5개에 그 주에 쓴 이용권 수를 더한 것보다 많지 않다 | 여러 요청의 순서 | 등록과 저장 때 두 번 셈 | REQ-WORKOUT-01 |
| R4 | 성공한 작업마다 추천이 하나 있고, 추천마다 성공한 작업이 하나 있다 | 여러 요청의 순서 | 임대 토큰, 한 트랜잭션 | 설계 erd |
| R5 | 끝난 작업은 다시 실행되거나 상태가 바뀌지 않는다 | 여러 요청의 순서 | 임대 토큰 | 설계 erd |
| R6 | 한 주의 추천 순번은 1부터 빈 번호 없이 이어진다 | 여러 요청의 순서 | uk_ai_routine_recommendation_member_id_week_start_date_ordinal | 설계 erd |

## 운동 (11개)

| ID | 절대 깨지면 안 되는 규칙 | 지키는 곳 | 지키는 장치 | 근거 |
|---|---|---|---|---|
| W1 | 같은 세션 UUID의 운동은 하나다 | DB 제약 | uk_workout_session_client_uuid | REQ-WORKOUT-21 |
| W2 | 삭제되지 않은 세션마다 운동 기록이 하나 있다 | 한 저장 안의 코드 | WorkoutSession | REQ-WORKOUT-28 |
| W3 | 운동 기록에는 완료한 세트가 하나 이상 있다 | 한 저장 안의 코드 | WorkoutRecordData | REQ-WORKOUT-17 |
| W4 | 운동 일정 하나는 완료 세션 하나와만 연결된다 | 여러 요청의 순서 | 일정 행 잠금, uk_routine_schedule_completed_session_id | REQ-WORKOUT-03 (D48) |
| W5 | 일정과 연결된 세션의 회원이 같다 | 한 저장 안의 코드 | findOwnedForUpdate | REQ-NF-02 |
| W6 | 미완료 일정은 살아 있는 본인 루틴을 가리킨다 | 여러 요청의 순서 | 루틴 행 잠금, 외래 키 | REQ-WORKOUT-02 |
| W7 | 저장된 운동 기록은 재전송으로 바뀌지 않는다 | 여러 요청의 순서 | 내용 비교 | REQ-WORKOUT-30 |
| W8 | 종목·횟수마다 기준 기록은 하나다 | 여러 요청의 순서 | 회원별 저장 잠금 | REQ-WORKOUT-31 (Q-WORKOUT-18) |
| W9 | 개인 최고 기록은 그 전에 저장된 같은 종목·횟수의 기록보다 무겁다 | 여러 요청의 순서 | 회원별 저장 잠금 | REQ-WORKOUT-31 (Q-WORKOUT-18) |
| W10 | 개인 최고 기록이 가리키는 세션의 회원이 같다 | 한 저장 안의 코드 | WorkoutSessionWriter | REQ-NF-02 |
| W11 | 루틴에는 종목이, 종목에는 세트 목표가 하나 이상 있고 순서가 이어진다 | 한 저장 안의 코드 | Routine | REQ-WORKOUT-02 |

## 식사 (12개)

| ID | 절대 깨지면 안 되는 규칙 | 지키는 곳 | 지키는 장치 | 근거 |
|---|---|---|---|---|
| M1 | 같은 식사 ID의 식사는 하나다 | DB 제약 | uk_meal_client_uuid | REQ-MEAL-13 |
| M2 | 사진 인식 하나로 만든 식사는 하나다 | DB 제약 | uk_meal_photo_recognition_id | 설계 meal |
| M3 | 식사에는 음식 항목이 하나 이상 있다 | 한 저장 안의 코드 | Meal | 설계 meal |
| M4 | 지운 식사는 되살아나지 않는다 | 여러 요청의 순서 | 행 잠금, @Version | REQ-MEAL-09 |
| M5 | 낮은 저장 순번이 높은 순번의 내용을 덮지 않는다 | 여러 요청의 순서 | clientRevision 비교, @Version | 설계 meal |
| M6 | 같은 버전을 본 수정 둘 가운데 하나만 적용된다 | 여러 요청의 순서 | If-Match, 행 잠금 | 설계 meal |
| M7 | 멱등 키 하나의 쓰기는 한 번만 적용되고, 성공 응답은 적용된 쓰기에만 남는다 | 여러 요청의 순서 | 멱등 키 행, 임대 시각 | 설계 meal |
| M8 | 사진 식사의 회원은 사진 인식의 회원과 같다 | 여러 요청의 순서 | 저장 때 확인 | REQ-NF-02 |
| M9 | 인식에 성공한 사진의 영역과 후보 번호는 1부터 이어진다 | 한 저장 안의 코드 | MealPhotoRecognition | 설계 meal |
| M10 | 식사 항목은 공용 음식이나 본인 음식만 가리킨다 | 한 저장 안의 코드 | findUsableByIdIn | REQ-MEAL-06 |
| M11 | 같은 생성 ID의 개인 음식은 하나다 | DB 제약 | uk_food_source_id | 설계 meal |
| M12 | 사진의 영역 하나에서 나온 식사 항목은 하나다 | 한 저장 안의 코드 | Meal | 설계 meal |

## 목표·코칭 (20개)

| ID | 절대 깨지면 안 되는 규칙 | 지키는 곳 | 지키는 장치 | 근거 |
|---|---|---|---|---|
| C1 | 회원마다 열린 코칭 계획은 하나를 넘지 않는다 | DB 제약 | uk_program_open_member_id | REQ-COACH-01 |
| C2 | 계획이 생긴 회원에게는 열린 계획이 있고, 닫힌 날과 다음 계획의 시작일이 같다 | 여러 요청의 순서 | 닫기와 열기를 한 트랜잭션에서 씀 | 설계 coaching |
| C3 | 회원·날짜마다 하루 목표는 하나다 | DB 제약 | uk_daily_goal_member_id_goal_date | REQ-COACH-03 |
| C4 | 판정한 하루 목표는 바뀌지 않는다 | 여러 요청의 순서 | 행 잠금, retarget의 판정 확인 | REQ-COACH-11 |
| C5 | 하루 목표는 그날 열려 있던 계획의 값이다 | 여러 요청의 순서 | 행 잠금. 겹친 하루는 문서가 허용 | REQ-COACH-03 (Q-COACH-03) |
| C6 | 열린 계획은 지금 프로필로 계산됐거나, 재계산 대기가 켜져 있거나, 회원이 다시 계산하지 않겠다고 골랐다. 직접 수정한 계획은 뺀다 | 여러 요청의 순서 | 커밋 뒤 메모리 이벤트 | REQ-COACH-17 |
| C7 | 회원·주마다 주간 조정은 하나다 | DB 제약 | uk_plan_adjustment_member_id_week_start_date | REQ-COACH-14 |
| C8 | 회원·주마다 주간 운동 목표는 하나다 | DB 제약 | uk_weekly_workout_goal_member_id_effective_week_start_date | REQ-COACH-16 |
| C9 | 첫 주 혜택은 회원마다 한 번이다 | 여러 요청의 순서 | 유일 키와 재시도 | REQ-COACH-16 |
| C10 | 이미 시작한 주의 운동 목표는 바뀌지 않는다 | 여러 요청의 순서 | 주 시작일 비교 | REQ-COACH-16 |
| C11 | 회원·주마다 주간 운동 판정은 하나다 | DB 제약 | uk_weekly_workout_judgment_member_id_week_start_date | REQ-COACH-16 |
| C12 | 주간 판정의 달성 여부는 인정 횟수가 목표 이상인지와 같다 | 한 저장 안의 코드 | WeeklyWorkoutJudgment | REQ-COACH-16 |
| C13 | 회원·날짜마다 체중 기록은 하나다 | DB 제약 | uk_weight_record_member_id_recorded_on | REQ-COACH-10 |
| C14 | 회원·주마다 주간 리포트는 하나다 | DB 제약 | uk_weekly_report_member_id_week_start_date | REQ-COACH-09 |
| C15 | 주간 리포트 도착 알림은 한 번 나간다 | 여러 요청의 순서 | 행 잠금, notified_at | REQ-COACH-09 |
| C16 | 회원·날짜마다 끼니 추천은 하나다 | DB 제약 | uk_last_meal_recommendation_member_id_recommendation_date | REQ-COACH-08 |
| C17 | 끼니 추천 알림은 한 번 나간다 | 여러 요청의 순서 | 행 잠금, notified_at | REQ-COACH-08 |
| C18 | 다시 추천은 하루 두 번을 넘지 않고, 추천 장 수는 쓴 횟수보다 많지 않다 | 여러 요청의 순서 | 행 잠금, 요청 시각 | REQ-COACH-08 |
| C19 | 음식 추천에는 항목이 있고 목표 채움에는 항목이 없다 | 한 저장 안의 코드 | LastMealRecommendation | REQ-COACH-08 |
| C20 | 겹친 목표 변경은 상대가 바꾼 값을 보지 못한 채 덮어쓰지 않는다 | 여러 요청의 순서 | 행 잠금, updated_at 비교 | 설계 coaching |

## 성장·뱃지 (9개)

| ID | 절대 깨지면 안 되는 규칙 | 지키는 곳 | 지키는 장치 | 근거 |
|---|---|---|---|---|
| G1 | 회원마다 성장 기록은 하나다 | DB 제약 | uk_growth_record_member_id | REQ-GROWTH-01 |
| G2 | 회원·날짜마다 하루 판정 기록은 하나다 | DB 제약 | uk_growth_daily_judgment_member_id_goal_date | REQ-GROWTH-06 |
| G3 | 회원·주마다 주간 판정 기록은 하나다 | DB 제약 | uk_growth_weekly_judgment_member_id_week_start_date | REQ-GROWTH-13 |
| G4 | 스트릭은 저장된 판정 기록 전체로 다시 센 값과 같다 | 여러 요청의 순서 | 회원별 잠금, @Version | REQ-GROWTH-06, REQ-GROWTH-07, REQ-GROWTH-13 |
| G5 | Growth의 판정 기록은 Coaching의 판정과 같다 | 여러 요청의 순서 | 발행 기록 | REQ-GROWTH-06, REQ-GROWTH-13 |
| G6 | 회원마다 같은 뱃지는 하나다 | DB 제약 | uk_member_badge_member_id_badge_id | REQ-GROWTH-08 |
| G7 | 조건을 채운 적이 있는 회원에게는 뱃지가 있고, 채운 적이 없는 회원에게는 없다 | 여러 요청의 순서 | 발행 기록, 보상 대사 | REQ-GROWTH-08 |
| G8 | 첫 기록·누적 뱃지마다 알림함에 알림이 하나 있다 | 여러 요청의 순서 | 발행 기록, 알림 키 | REQ-GROWTH-08 |
| G9 | 온보딩한 회원에게 성장 기록이 있고 시작일은 온보딩한 날이다 | 여러 요청의 순서 | 발행 기록 | REQ-GROWTH-01 |

## 회원 (8개)

| ID | 절대 깨지면 안 되는 규칙 | 지키는 곳 | 지키는 장치 | 근거 |
|---|---|---|---|---|
| B1 | 소셜 계정 하나에는 회원이 하나다 | DB 제약 | uk_social_account_provider_provider_user_id | REQ-MEMBER-01 |
| B2 | 온보딩 시각, 닉네임, 프로필은 모두 있거나 모두 없다 | 한 저장 안의 코드 | Member | REQ-MEMBER-05 |
| B3 | 탈퇴 회원에게는 닉네임, 프로필, 소셜 계정, 기기, 알림이 없다 | 여러 요청의 순서 | 회원 행 잠금 | REQ-NF-09 |
| B4 | 앱 설치 하나에는 기기가 하나다 | DB 제약 | uk_member_device_install_id | REQ-MEMBER-12 |
| B5 | FCM 토큰 하나에는 기기가 하나다 | DB 제약 | uk_member_device_fcm_token | REQ-MEMBER-12 |
| B6 | 회원마다 같은 알림 키의 알림은 하나다 | DB 제약 | uk_member_notification_member_id_notification_key | REQ-MEMBER-12 |
| B7 | 탈퇴하고 2일이 지나면 삭제 대상 테이블에 그 회원의 행이 없다 | 여러 요청의 순서 | 탈퇴 핸들러 4개, 매일 정리 | REQ-NF-09 |
| B8 | 탈퇴한 회원은 활성 상태로 돌아가지 않는다 | 여러 요청의 순서 | 회원 행 잠금 | REQ-MEMBER-10 |

## 이벤트·관리자 (6개)

| ID | 절대 깨지면 안 되는 규칙 | 지키는 곳 | 지키는 장치 | 근거 |
|---|---|---|---|---|
| E1 | 업무 저장과 그 이벤트의 발행 기록은 함께 남거나 함께 없다 | 여러 요청의 순서 | 한 트랜잭션 | 설계 ADR-0035 |
| E2 | 처리하지 않은 발행 기록에는 다음 시도가 있거나, 다섯 번 실패해 멈춘 기록이다 | 여러 요청의 순서 | 릴레이 | 설계 ADR-0035 |
| E3 | 같은 이벤트를 두 번 전달해도 결과가 같다 | 여러 요청의 순서 | 핸들러의 멱등 | REQ-NF-12 |
| A1 | 사진 하나의 검수는 하나다 | DB 제약 | uk_correction_review_photo_recognition_id | REQ-ADMIN-05 |
| A2 | 반려한 검수에는 사유가 있다 | DB 제약 | ck_correction_review_reject_reason | REQ-ADMIN-05 |
| A3 | 검수한 사진은 인식에 성공했고 식사에 쓰였다 | 한 저장 안의 코드 | CorrectionReviewCommandService | REQ-ADMIN-03 |
