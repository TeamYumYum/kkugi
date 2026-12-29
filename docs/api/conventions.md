# API 공통 규약

| 항목 | 값 |
|---|---|
| 상태 | 초안 (제안). 백엔드 공통 담당 확정 전. `ApiResponse`·`ErrorCode`·`GlobalExceptionHandler`·`SecurityConfig`의 "초안" 표시와 함께 확정한다 |
| 소유 | 백엔드 공통 담당 |
| 적용 | Spring `/api/v1/**`. Spring ↔ FastAPI 내부 호출은 12장 |
| 관련 | [ADR-0007](../adr/0007-backend-feature-package.md), [ADR-0009](../adr/0009-openapi-contract-generation.md), [ADR-0013](../adr/0013-rest-fcm-sse.md), [contracts/README.md](../../contracts/README.md), `backend/.../global/`, `web/src/api/client.ts`, `.harness/templates/spring-java/domain/Controller.java` |

이미 코드에 있는 것은 그대로 적고, 아직 없는 것은 `(가정)`으로 표시했다. 확정하면 표기를 지우고 코드와 맞춘다.

## 1. 기본

- REST + JSON. 모든 CRUD·조회(ADR-0013).
- 접두사는 `/api/v1`. 컨트롤러 템플릿과 웹 클라이언트(`API_BASE`)가 이미 이 값을 쓴다.
- 서버 → 클라이언트 푸시는 FCM, 스트리밍은 RAG 채팅 SSE 한 곳만. WebSocket 없음.
- 폰·웹은 Spring만 안다. FastAPI(`/ai/**`)는 Spring `infrastructure/ai`만 부른다.
- 문자 인코딩은 UTF-8. `Content-Type: application/json; charset=utf-8`.

## 2. 경로와 명명

| 규칙 | 예 | 상태 |
|---|---|---|
| 리소스는 명사, kebab-case | `/api/v1/meals`, `/api/v1/workout-sessions` | (가정) |
| 복수형 | `/meals`, `/routines` | (가정) 미결. 스캐폴드 템플릿은 스캐폴드 이름을 그대로 kebab-case로 쓰므로(`MealRecord` → `/meal-record`) 복수형으로 하려면 이름을 복수로 넘기거나 생성 후 고친다 |
| 로그인 사용자 자신의 리소스는 `me` | `/members/me`, `/members/me/profile` | (가정) |
| 경로에 다른 회원 ID를 노출하지 않는다. memberId는 토큰에서 얻는다 | `/meals?date=2026-10-04` | (가정) |
| 하위 리소스는 중첩 1단계까지 | `/meals/{mealId}/items` | (가정) |
| 상태를 바꾸는 행위는 하위 POST | `POST /workout-sessions/{id}/complete` | (가정) |
| 경로 변수는 `{id}` 또는 `{리소스Id}` | `{mealId}` | (가정) |
| 쿼리 파라미터는 camelCase | `?date=`, `?from=&to=`, `?page=&size=` | (가정) |

## 3. 요청

- 본문은 JSON, 필드는 camelCase. Java record 필드명이 그대로 나간다.
- 본문 검증은 `@Valid`와 Bean Validation. 검증 실패는 400 `INVALID_INPUT`(5장).
- 날짜는 `yyyy-MM-dd`, 시각은 오프셋이 있는 ISO-8601(`2026-10-04T18:30:00+09:00`) (가정). 서버는 Asia/Seoul로 해석한다.
- 열거 값은 대문자 SNAKE_CASE 문자열. 모르는 값은 400.
- 파일 업로드(식사 사진)는 `multipart/form-data`, 파일 파트 이름은 `image`, 나머지 필드는 `request` JSON 파트 (가정). 최대 크기는 설정값.
- 음식 인식 `POST /api/v1/food-recognitions`는 `image` 파트와 선택 텍스트 파트 `clientUuid`(UUID 문자열)를 받는다. 값이 하나뿐이라 `request` JSON 파트를 두지 않는다(S15P31E101-719). 파일 자체는 10MiB 이하이며, 앞 바이트로 JPEG·PNG·WebP를 판별한다(S15P31E101-174).
- 멱등 키가 필요한 요청은 본문 필드로 받는다(`clientUuid`). 별도 헤더 규약은 두지 않는다 (가정, 7장).

식사 저장 `POST /api/v1/meals`는 선택 필드 `fromLastMealCard`(Boolean)를 받는다.
마지막 끼니 카드에서 시작한 기록만 true이며, 생략하거나 null이면 false다.
같은 UUID로 다시 저장하면 처음 값을 유지한다. 식사 수정 요청에는 이 필드가 없다. (2026-11-17, S15P31E101-759)

## 4. 응답

모든 응답은 `ApiResponse<T>`로 포장한다(ADR-0007). 코드에 있는 모양:

```json
{ "success": true,  "data": { "...": "..." }, "error": null }
{ "success": false, "data": null, "error": { "code": "NOT_FOUND", "message": "리소스를 찾을 수 없다" } }
```

| 상황 | HTTP | 본문 | 상태 |
|---|---|---|---|
| 조회·수정 성공 | 200 | `data`에 리소스 | 코드 |
| 비동기 접수 | 202 Accepted | 접수 직후 상태. 결과는 조회로 확인한다 | 코드 |
| 생성 성공 | 201 + `Location` | `data`에 생성된 리소스. `Location`은 생성된 리소스의 경로이며 상대 경로도 된다([RFC 9110 §15.3.2·§10.2.2](https://www.rfc-editor.org/rfc/rfc9110.html#section-15.3.2)) | 코드 |
| 삭제·본문 없는 성공 | 200, `data: null` | 204를 쓰지 않는다. 포장을 유지해 생성 타입이 단순해진다 | (가정) |
| 목록 | 200 | `data: { "items": [...], "page": 0, "size": 20, "totalElements": 57 }` | (가정) |
| 실패 | 오류 코드의 상태(5장) | `error.code`·`error.message` | 코드 |

- 따로 조회하는 경로가 없는 하위 리소스를 만들면 `Location`에 상위 리소스의 경로를 둔다. 예를 들어 관리자 검수 `POST /api/v1/admin/correction-pairs/{photoRecognitionId}/review`는 검수 결과를 쌍 상세에서 보여 주므로 `Location`이 쌍 상세 경로다(S15P31E101-204).
- 식사 사진은 서버가 바이트를 내려주지 않는다. 사진 인식·식사 상세·관리자 검수 쌍 응답의 `photoUrl`이 S3 비공개 경로의 GET presigned URL(유효 시간 10분)이고, 클라이언트는 그 주소를 **인증 헤더 없이** GET 한다. S3에 `Authorization` 헤더를 함께 보내면 거절된다. 주소가 만료되면 그 응답을 다시 받아 새 주소를 쓴다. 본인 소유 사진 인식과 식사, ADMIN의 검수 대상에서만 주소를 만든다. S3로 옮기기 전에 저장된 사진은 서버 시작 때 GPS를 지워 옮기며(S15P31E101-390), 옮기지 못한 사진(GPS를 지웠다고 확인할 수 없거나 저장 실패)만 `photoUrl`이 `null`이다. 사진을 저장소에 쓰지 못하면 사진 인식은 503 `MEAL_PHOTO_STORAGE_UNAVAILABLE`이다.
- 관리자 일괄 승인 `POST /api/v1/admin/correction-pairs/bulk-approve`는 결과를 쌍마다 하나씩 만들지만 가리킬 리소스가 하나가 아니므로 201이 아니라 200이고 `Location`이 없다. `data`는 승인한 건수와 건너뛴 건수다. 쌍마다 따로 저장하므로 중간에 실패하면 앞서 승인한 쌍은 남는다(S15P31E101-316).
- 운동 그림은 서버가 아니라 S3 공개 주소 `https://kkugi-storage.s3.ap-northeast-2.amazonaws.com/exercise-images/{파일 이름}`에서 인증 없이 받는다. 주소는 운동 목록 응답의 `startImageUrl`·`endImageUrl`이다. 그림을 바꿀 때는 파일 이름을 바꾸므로 `Cache-Control: public, max-age=2592000`(30일)이 붙어 있다(S15P31E101-280).

- `null` 필드는 생략하지 않고 `null`로 보낸다. 생성 타입에서 optional과 nullable이 구분되도록 `@Schema(nullable = true)`를 적는다 (가정).
- 전체가 한 단위인 관리자 조회(학습 데이터셋 입력인 승인 쌍 전체, S15P31E101-744)는 페이지로 나누지 않고 `data: { "items": [...] }`로 준다.
- 페이징은 offset 방식. `page` 0부터, `size` 기본 20·최대 100, `sort=field,desc` (가정). 무한 스크롤이 필요한 목록(식사 기록 등)은 날짜 범위 조회로 대신한다.
- 시각은 요청과 같은 ISO-8601 오프셋 형식으로 돌려준다.
- 응답 DTO는 `dto/response/{기능}Response` record이고 `static from(entity)`로 만든다(ADR-0007). service는 response를 모른다.

## 5. 오류

- `error.code`는 공통 코드면 `ErrorCode` enum 이름, Meal 업무 오류면 HTTP 경계에서 정한 공개 문자열이다. 클라이언트는 `code`로만 분기하고 `message`로 분기하지 않는다.
- 공통 코드(코드에 있음): `INVALID_INPUT` 400, `UNAUTHORIZED` 401, `FORBIDDEN` 403, `NOT_FOUND` 404, `METHOD_NOT_ALLOWED` 405, `CONFLICT` 409, `INTERNAL_ERROR` 500.
- 음식 사진 입력에는 `CONTENT_TOO_LARGE` 413(파일·multipart 상한 초과), `UNSUPPORTED_MEDIA_TYPE` 415(요청 또는 파일 형식 오류)를 사용한다. 파트 누락은 `INVALID_INPUT` 400이다(S15P31E101-174). 형식은 맞지만 파일 구조를 읽을 수 없어 촬영 위치(GPS)를 지웠는지 확인할 수 없는 사진도 415다(S15P31E101-328).
- 인증 코드(S15P31E101-30에서 추가): `AUTH_SOCIAL_TOKEN_INVALID` 401, `AUTH_TOKEN_EXPIRED` 401, `AUTH_REFRESH_INVALID` 401, `AUTH_REVIEW_LOGIN_INVALID` 401(심사용 로그인, S15P31E101-312). 보안 필터 단계의 실패는 공통 `UNAUTHORIZED`·`FORBIDDEN`이다. 상황별 대응은 [인증 설계 6장](../design/auth.md)에 있다.
- Member 코드(S15P31E101-132에서 추가): `MEMBER_NICKNAME_LENGTH` 400, `MEMBER_NICKNAME_CHARACTER` 400, `MEMBER_HEIGHT_OUT_OF_RANGE` 400, `MEMBER_WEIGHT_OUT_OF_RANGE` 400, `MEMBER_BIRTH_DATE_IN_FUTURE` 400, `MEMBER_UNDER_MIN_AGE` 400, `MEMBER_ALREADY_ONBOARDED` 409, `MEMBER_NOT_ONBOARDED` 403, `MEMBER_WITHDRAWN` 401(S15P31E101-282, 탈퇴한 회원의 남은 액세스 토큰. S15P31E101-294부터 탈퇴한 회원의 리프레시 토큰으로 재발급할 때도). 규칙과 예시는 [Member 모델 문서 1.1](../design/models/member.md)에 있다.
- Meal 코드: `MEAL_EATEN_AT_OUT_OF_RANGE` 400, `MEAL_ITEM_REQUIRED` 400, `MEAL_PAST_DAY_LOCKED` 409, `MEAL_ALREADY_DELETED` 409(S15P31E101-76), `MEAL_CLIENT_UUID_CONFLICT` 409, `MEAL_CLIENT_REVISION_CONFLICT` 409(S15P31E101-151), `MEAL_PHOTO_RECOGNITION_CONFLICT` 409(S15P31E101-175), `MEAL_PHOTO_STORAGE_UNAVAILABLE` 503(사진 저장소에 쓰지 못함, 사진 인식을 남기지 않으므로 다시 보낸다, S15P31E101-387). 규칙과 예시는 [Meal 모델 문서 1.1](../design/models/meal.md)에 있다.
- Meal model은 업무 실패를 `MealException`의 구체 예외 타입 여섯 개로 구별한다. 예외는 업무 의미와 메시지를 가지며 HTTP 상태나 공개 코드, 공통 오류 메타데이터 인터페이스·enum을 가지지 않는다. `GlobalExceptionHandler`가 HTTP 경계에서 각 타입을 위 공개 코드와 상태로 매핑하고 기존 메시지를 응답에 담는다. 응용 계층은 실제로 복구할 수 있는 경우에만 예외를 잡으며, 나머지 업무 예외는 그대로 전파한다(S15P31E101-151).
- 공통 단계의 실패(요청 해석, Bean Validation, 인증)와 아직 옮기지 않은 컨텍스트 코드는 `ErrorCode` enum과 `BusinessException(ErrorCode)`를 그대로 쓴다. 코드를 옮길 때는 공개 코드 문자열과 HTTP 상태를 바꾸지 않는다.
- 도메인 코드 이름은 `{도메인}_{이유}` (가정). 예 `MEMBER_ALREADY_ONBOARDED` 409, `MEMBER_NOT_ONBOARDED` 403, `MEAL_RECOGNITION_UNAVAILABLE` 503.
- 음식 인식 서버가 실패하거나 시간이 지나도 사진과 `status=FAILED` 기록을 만들고 201을 반환한다. 실패한 사진도 후속 식사 기록에 연결할 수 있어야 하기 때문이다(S15P31E101-174).
- Workout 루틴 코드(S15P31E101-113): `WORKOUT_ROUTINE_NOT_FOUND` 404(타인 루틴도 동일), `WORKOUT_ROUTINE_INVALID` 400(이름·구성·목표·휴식·하위 항목 참조), `WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE` 400(신규 선택 불가 종목)이다. 루틴의 소유자 검증과 입력 정책은 2026-10-21 승인 플랜을 따른다.
- Workout 일정 코드(S15P31E101-118): `WORKOUT_SCHEDULE_INVALID` 400(식별자·날짜·루트 상태 입력), `WORKOUT_SCHEDULE_NOT_FOUND` 404(일정 조회·이동의 타인 리소스도 동일), `WORKOUT_SCHEDULE_ALREADY_COMPLETED` 409(완료된 소유 일정에 다른 완료 연결, 날짜 이동 또는 삭제)다. 업로드에서 없거나 타인인 일정 출처는 오류로 거절하지 않고 기록만 저장한다. 일정 API(S15P31E101-97)는 기간 조회가 366일을 넘으면 `WORKOUT_SCHEDULE_INVALID` 400, 예약 시 없거나 타인인 루틴은 `WORKOUT_ROUTINE_NOT_FOUND` 404로 응답한다.
- Workout 기록 업로드 코드(S15P31E101-116): `WORKOUT_SESSION_CONTENT_CONFLICT` 409(같은 UUID의 다른 내용), `WORKOUT_SESSION_DELETED` 409(삭제 표식이 있는 UUID), `WORKOUT_SESSION_CLIENT_UUID_CONFLICT` 409(다른 회원이 쓴 UUID)다. 본문 구조, 수치·시각·완료 세트 검증과 카탈로그에 없는 종목은 `INVALID_INPUT` 400이다. 제공 중단 종목과 기록 기준이 바뀐 종목은 거절하지 않는다.
- Workout 기록 조회 코드(S15P31E101-101): `WORKOUT_SESSION_NOT_FOUND` 404(기록 상세의 없음·타인·삭제 표식 기록), `WORKOUT_SESSION_RANGE_INVALID` 400(기록 기간 조회가 366일을 넘음)다. 완료 기록 삭제 API는 두지 않는다(REQ-WORKOUT-30).
- Workout AI 루틴 추천 코드(S15P31E101-573): `WORKOUT_AI_RECOMMENDATION_LIMIT_EXCEEDED` 429(이번 주 5회를 다 씀), `WORKOUT_AI_RECOMMENDATION_UNAVAILABLE` 503(AI 실패·결과 확인 실패·시도 소진·후보 400개 초과는 횟수를 세지 않는다. 기존 동기 경로의 55초 대기 초과는 아래 문장을 따른다), `WORKOUT_AI_RECOMMENDATION_NOT_FOUND` 404(없거나 다른 회원의 추천), `WORKOUT_AI_RECOMMENDATION_IN_PROGRESS` 409(같은 회원의 추천 작업이 진행 중. 작업 테이블의 유일 키가 서버 대수와 관계없이 막는다, S15P31E101-807)다. 추천 작업 조회의 `WORKOUT_AI_RECOMMENDATION_JOB_NOT_FOUND` 404는 없거나 다른 회원의 작업이다(S15P31E101-807). 기존 동기 경로가 55초 안에 작업이 끝나지 않으면 `WORKOUT_AI_RECOMMENDATION_UNAVAILABLE` 503이다. 이 503은 작업을 취소하지 않는다. 작업이 나중에 끝나면 추천이 저장되고 횟수에 센다. 결과는 사용 현황에서 찾는다(S15P31E101-807). 설문 규칙 위반은 `INVALID_INPUT` 400, 프로필 없음은 `MEMBER_NOT_ONBOARDED` 403이다.
- Admin 코드(S15P31E101-204): `ADMIN_ALREADY_REVIEWED` 409다. 이미 검수 결과가 있는 쌍을 다시 승인하거나 반려하면 이 코드로 응답한다. 두 관리자가 동시에 검수해 DB 유일 키에 막힌 쪽도 같은 코드다. 검수 결과는 바꾸지 않는다(Q-ADMIN-05). 규칙은 [Admin 모델 문서 1.1](../design/models/admin.md)에 있다.
- Admin 모델 버전 코드(S15P31E101-655): `ADMIN_MODEL_REGISTRY_UNAVAILABLE` 503(MLflow 레지스트리에 닿지 못함, 오류 본문은 싣지 않는다), `ADMIN_MODEL_VERSION_NOT_PROMOTABLE` 409(Staging·Archived가 아니거나 READY가 아닌 버전의 승격), `ADMIN_MODEL_PRODUCTION_CHANGED` 409(화면이 본 Production 버전이 서버의 지금 Production과 다름. 아무것도 바꾸지 않는다)다. 없는 버전은 공통 `NOT_FOUND` 404다.
- Coaching 마지막 끼니 코드(S15P31E101-513): `LAST_MEAL_REFRESH_UNAVAILABLE` 409(오늘 아님, 추천 없음, 숨김, 횟수 소진, 목표 채움, 남은 열량 상한 초과), `LAST_MEAL_REFRESH_IN_PROGRESS` 409(만료되지 않은 다시 추천 진행 중)다.
  숨김은 그날 기준 시각 이후 식사나 카드로 기록한 식사가 있는 경우다. 지운 식사는 제외한다.
  숨겨진 카드의 다시 추천 요청은 상태를 바꾸거나 작업을 넣지 않는다.
- Coaching 주간 운동 목표 코드(S15P31E101-258): `WEEKLY_WORKOUT_GOAL_OUT_OF_RANGE` 400(1~7 밖의 정수). 소수·빈 값·본문 없음은 요청 해석 단계에서 공통 `INVALID_INPUT` 400이다.
- Coaching 목표 칼로리 코드(S15P31E101-499): `COACHING_RECALC_UNAVAILABLE` 503(다시 계산 중 계산 서버 실패. 목표와 재계산 대기는 그대로라 다시 보내면 된다), `COACHING_TARGET_OUT_OF_RANGE` 400(직접 수정 값이 추천값의 80~120% 밖이거나 성별 하한 미만). 다시 계산하는 사이 계획이 바뀌면 공통 `CONFLICT` 409다.
- 검증 실패 메시지는 `필드명: 메시지` 한 건(첫 번째 오류)이다. 전체 필드 오류 목록이 필요해지면 `error.details` 배열을 추가하되 기존 필드는 유지한다 (가정).
- 값을 필드 타입으로 바꾸지 못한 실패(날짜 형식 오류 등)는 `필드명: 형식이 올바르지 않다`라는 고정 문구다. 프레임워크의 기본 문장에는 Java 타입과 어노테이션 이름이 들어 있어 응답에 싣지 않는다(REQ-NF-04).
- 처리되지 않은 예외는 500과 고정 메시지. 내부 메시지는 로그에만 남는다.
- 다른 회원의 리소스는 존재를 숨기기 위해 403이 아니라 404 (가정, 요구사항 공통 미결).
- 401·403은 보안 필터 단계에서 나므로 `SecurityConfig`의 EntryPoint·AccessDeniedHandler가 같은 `ApiResponse` 모양을 쓴다. 구현은 S15P31E101-30이다.

## 6. 인증

인증 방식은 [ADR-0019](../adr/0019-jwt-resource-server-auth.md)(2026-10-22 채택)에서 정했고, 토큰·흐름·환경 변수의 상세는 [인증 설계 문서](../design/auth.md)가 현행에 맞춰 유지한다. 이 절은 API 규약으로서의 요약이다.

- 전달은 `Authorization: Bearer <access token>` 헤더만이다. 쿠키는 쓰지 않는다. 폰과 웹이 같다.
- 액세스 토큰과 리프레시 토큰은 JWT다. 수명은 [인증 설계 문서](../design/auth.md)의 값이 기준이며, 리프레시 토큰은 재발급할 때마다 수명이 새로 시작한다(Q-MEMBER-03). 리프레시 토큰은 Redis에 두고 재발급 시 이전 토큰을 폐기한다. 로그아웃은 리프레시 토큰을 지운다. 액세스 토큰 블랙리스트는 두지 않는다.
- 공개 경로: `/actuator/**`(관리 포트 전용, 외부에 닿지 않음), `/v3/api-docs/**`, `/swagger-ui/**`(nginx를 거치면 Basic 인증), `POST /api/v1/auth/login/{provider}`, `POST /api/v1/auth/refresh`, `POST /api/v1/payments/webhooks/toss`(서명으로 확인, ADR-0038). 나머지 `/api/v1/**`는 인증 필수.
- 토큰에는 memberId와 role만 담는다. 신체 정보 같은 개인정보는 넣지 않는다.
- 컨트롤러는 인증 principal에서 memberId를 받는다. 경로·본문·쿼리에 memberId를 두지 않는다(2장).
- 관리자 API는 `ADMIN` 역할 검사. 실패는 403 `FORBIDDEN`. `/api/v1/admin/**`는 보안 필터가 요청 본문과 쿼리를 읽기 전에 역할을 확인하므로, USER가 형식이 틀린 요청을 보내도 400이 아니라 403이다. 컨트롤러의 `@PreAuthorize`도 그대로 둔다(S15P31E101-204).
- 온보딩을 마치지 않은 회원은 인증 경로, 온보딩 API, 탈퇴 API, 관리자 API 말고는 부를 수 없다. 관리자 API는 ADMIN만 부르므로 관리자만 면제된다(S15P31E101-266). 실패는 403 `MEMBER_NOT_ONBOARDED`다. 탈퇴한 회원은 관리자 API를 포함해 401 `MEMBER_WITHDRAWN`이다(S15P31E101-282). 예외 경로와 동작은 [인증 설계 4장](../design/auth.md)에 있다.
- 개발용 이메일 로그인 `POST /api/v1/auth/login/dev`는 설정으로 켠 환경에서만 존재하고, 꺼진 환경에서는 404다. 운영에서는 인공 트래픽용으로 켠다([인증 설계](../design/auth.md) 5.5절 6항).
- 주간 리포트 관리자 수동 실행 `POST /api/v1/admin/weekly-reports/run`도 설정(`WEEKLY_REPORT_MANUAL_RUN_ENABLED`)으로 켠 동안만 존재하고 꺼지면 404다. 관리자 API라 대상 회원 ID를 본문에 받는다. 이 점이 2장 "memberId는 토큰에서 얻는다"의 예외다. 시험용이라 계약 파일에 넣지 않는다(S15P31E101-520, 배포 Runbook).
- 마지막 끼니 추천 관리자 수동 실행 `POST /api/v1/admin/last-meal-recommendations/run`도 같다. 설정(`LAST_MEAL_MANUAL_RUN_ENABLED`)으로 켠 동안만 존재하고, 대상 회원 ID를 본문에 받으며, 계약 파일에 넣지 않는다(S15P31E101-671, 배포 Runbook).
- 웹은 공통 클라이언트 `web/src/api/client.ts`가 로그인·재발급 요청을 뺀 요청에 헤더를 붙이고 쿠키를 보내지 않는다. 401이면 재발급을 한 번 하고 원래 요청을 한 번 다시 보내며, 재발급이 거절되면 세션을 지우고 로그인 화면으로 보낸다(S15P31E101-266). Android는 `:core`의 `BearerInterceptor`가 서버 주소 호스트의 요청 가운데 로그인·재발급 경로를 뺀 요청에 헤더를 붙인다(S15P31E101-150). 그 요청이 401 `UNAUTHORIZED`·`AUTH_TOKEN_EXPIRED`를 받으면 `TokenAuthenticator`가 재발급을 한 번 하고 원래 요청을 한 번 다시 보낸다. 재발급이 거절되면 토큰을 지우고 로그인 화면으로 보낸다(S15P31E101-134, [인증 설계 8장](../design/auth.md)).

## 7. 멱등과 재시도

다시 추천 요청은 멱등이 아니므로 자동 재시도하지 않는다.
진행 중 409는 오류가 아니라 조회로 이어 가라는 신호다.

- 운동 기록 업로드(`POST /api/v1/workout-sessions`)는 폰이 만든 `clientUuid`를 본문에 담는다. 새 기록은 201이다. 같은 회원이 같은 UUID로 같은 내용을 다시 보내면 같은 세션 ID를 200으로 돌려준다. 저장 응답의 `newRecords`는 이번에 추가한 PR 목록이며 기준선은 제외한다. 재전송의 `newRecords`는 빈 목록이다(S15P31E101-562). 시각의 오프셋 표기나 중량의 소수 자리처럼 표기만 다르면 같은 내용이다. 재전송으로 볼 수 없는 세 경우, 곧 같은 UUID의 다른 내용(`WORKOUT_SESSION_CONTENT_CONFLICT`), 삭제 표식이 있는 UUID(`WORKOUT_SESSION_DELETED`), 다른 회원이 쓴 UUID(`WORKOUT_SESSION_CLIENT_UUID_CONFLICT`)는 기존 기록을 그대로 두고 409다. 폰은 2xx를 서버 저장 완료로, 400과 409를 재시도하지 않는 확인 필요로, 아래의 재시도 대상 실패를 다시 보낼 실패로 처리한다. 같은 회원의 저장은 서버가 한 번에 하나씩 처리하므로, 같은 UUID·같은 내용의 최초 저장이 동시에 와도 하나는 201, 나머지는 200이다. 다른 회원이 같은 UUID를 동시에 처음 저장하면 한쪽이 500이며, 다시 보내면 409로 판정된다. 규칙은 [Workout 모델 문서 2.2](../design/models/workout.md)에 있다(S15P31E101-116, 요구사항 Workout D43-D47).
- 식사 저장(`POST /api/v1/meals`)은 같은 화면에서 입력이 바뀔 수 있어 `clientUuid`와 함께 저장 순번 `clientRevision`을 받는다. 같은 회원이 보낸 같은 UUID는 한 식사이고, 높은 순번은 오늘 식사를 고치며, 같은 순번·같은 내용과 늦게 온 낮은 순번은 현재 식사를 200으로 돌려준다. 재전송으로 볼 수 없는 두 경우, 곧 다른 회원이 쓴 UUID와 같은 순번의 다른 내용은 409(`MEAL_CLIENT_UUID_CONFLICT`, `MEAL_CLIENT_REVISION_CONFLICT`)다. 규칙은 [Meal 모델 문서 2.2](../design/models/meal.md)에 있다.
- 개인 음식 생성(`POST /api/v1/foods`)은 폰이 생성 화면을 열 때 만든 `clientUuid`를 받는다. 같은 회원이 같은 UUID로 다시 보내면 내용을 비교하지 않고 이미 만든 음식을 200으로 돌려준다. 입력을 바꾸면 폰이 새 UUID를 쓴다. 새 음식은 201과 `Location`(`/api/v1/foods/{id}`)이다. 같은 UUID의 첫 요청이 동시에 와서 한쪽이 유일 제약에 걸리면, 서버가 먼저 만든 음식을 다시 읽어 200으로 돌려준다. 다른 회원이 쓴 UUID는 409 `CONFLICT`다. 규칙은 [Meal 모델 문서 2.2](../design/models/meal.md) 음식에 있다(S15P31E101-656).
- 음식 인식(`POST /api/v1/food-recognitions`)은 폰이 사진을 읽을 때 만든 `clientUuid`를 받는다. 응답을 받지 못해 같은 사진을 다시 보낼 때 같은 값을 쓰고, 다시 찍거나 다른 사진을 고르면 새 값을 쓴다. 새 사진 인식은 201과 `Location`이다. 같은 회원이 같은 UUID로 다시 보내면 사진을 비교·저장·인식하지 않고 기존 사진 인식을 200으로 돌려준다. 같은 UUID의 첫 요청이 동시에 오면 한 요청만 인식하고, 나머지는 그 요청이 끝나기를 최대 15초 기다린 뒤 같은 사진 인식을 200으로 돌려준다. 앞 요청이 기록하지 못하고 끝났으면 기다린 요청이 인식해 201을 받는다. Redis에 닿지 못하거나 15초를 넘기면 기다리지 않고 인식한다. 이때 한쪽이 유일 제약에 걸리면, 서버가 먼저 만든 사진 인식을 다시 읽어 200으로 돌려준다. 다른 회원이 쓴 UUID는 409 `CONFLICT`, UUID 형식이 아니면 400 `INVALID_INPUT`이다. 값이 없으면 지금처럼 보낼 때마다 새 사진 인식이다. 규칙은 [Meal 모델 문서 2.2](../design/models/meal.md) 사진 인식에 있다(S15P31E101-719).
- AI 루틴 추천 작업 등록(`POST /api/v1/routine-recommendations/ai/jobs`)은 앱이 만든 `clientRequestId`를 본문에 담는다. 새 작업은 202다. 같은 회원이 같은 `clientRequestId`로 다시 보내면 내용을 비교하지 않고 처음 만든 작업을 202로 돌려준다. 이 확인은 한도(429)와 진행 중(409) 확인보다 먼저라, 작업의 상태와 관계없이 같은 작업이 나온다. 같은 키의 첫 요청이 동시에 와서 한쪽이 유일 제약에 걸리면, 서버가 먼저 만든 작업을 다시 읽어 202로 돌려준다. 다른 회원이 쓴 같은 키는 별개 작업이다. 끝난 작업은 7일 뒤 지우므로, 그 뒤에 같은 키로 보내면 새 작업이 된다. 결과는 작업 조회(`GET /api/v1/routine-recommendations/ai/jobs/{jobId}`)로 본다(S15P31E101-807).
- 식사 저장과 운동 기록 업로드의 응답에는 `newBadges`가 있다. 이 기록으로 받은 **첫 기록 뱃지** 목록이다. 새 저장과 재전송이 같은 목록을 돌려주고, 받은 것이 없으면 빈 목록이다. 누적 뱃지(운동 볼륨·단백질)는 담기지 않는다. 마일스톤 뱃지도 판정을 거쳐 나중에 정해지므로 담기지 않는다. 충돌(409)은 오류 응답이라 이 칸 자체가 없다. 운동 응답의 `newRecords`(PR)와 뜻이 다른 칸이다(S15P31E101-589. 재전송과 누적 뱃지는 S15P31E101-790).
- 온보딩 완료처럼 "한 번만" 하는 요청은 두 번째부터 409 `CONFLICT` 계열 코드.
- 클라이언트 재시도는 GET, PUT과 멱등이 보장된 POST·DELETE에만 한다. 그 밖의 POST·DELETE는 자동 재시도하지 않는다. PUT은 같은 요청을 다시 보내도 결과가 같아야 한다. 예: 알림 기기 등록 `PUT /api/v1/members/me/devices/{installId}`와, 이미 없어도 성공하는 해제 `DELETE`(S15P31E101-360).
- 재시도하는 실패는 응답을 받지 못한 네트워크 오류와 429, 502, 503, 504다. 백그라운드 전송은 500도 재시도한다. 일시적인 서버 장애도 500으로 나오며, 요구사항 Workout D43이 일시 오류의 자동 재시도를 요구하기 때문이다. 그 밖의 4xx와 화면 요청의 500은 다시 보내도 결과가 같으므로 재시도하지 않는다.
- 401은 6장의 재발급 규칙을 따른다. 재발급 뒤 한 번 다시 보내는 요청은 재시도 횟수에 넣지 않으며, 재발급 요청 자체는 재시도하지 않는다. 재발급이 거절되어 멈춘 백그라운드 전송은 회원이 다시 로그인하면 이어서 보낸다.
- 대기 시간은 full jitter로 고른다. n번째 실패 뒤에는 0 이상 `min(상한, 기준 × 2^(n-1))` 미만에서 고르게 고른다. 같은 순간에 실패한 기기들이 같은 순간에 다시 보내지 않게 하기 위해서다.
- 응답에 초 단위 `Retry-After`가 있으면 그 값에 위에서 고른 대기를 더해 기다린다. 둘 중 큰 값만 쓰면 모든 기기가 같은 순간에 다시 보내기 때문이다. 합이 상한을 넘으면 상한만큼 기다린다. 날짜 형식이거나 읽을 수 없는 값이면 헤더가 없는 것으로 본다.
- 화면 요청 (가정): 회원이 화면에서 결과를 기다리는 요청이다. 최대 3회 시도하고, 대기는 1번째 실패 뒤 0-1초, 2번째 실패 뒤 0-2초에서 고른다. 실패했을 때 고른 대기가 끝나는 시각이 첫 요청부터 5초를 넘으면 기다리지 않고 바로 11장의 안내 메시지를 보인다. 진행 중인 요청은 끊지 않으며, 요청 하나의 대기는 요청별 타임아웃이 맡는다(15장 미결).
- 백그라운드 전송 (가정): 운동 기록 업로드처럼 기기에 먼저 저장하고 WorkManager가 보내는 요청이다([ADR-0014](../adr/0014-offline-meal-and-current-product-scope.md)가 유지한 기존 전송 구조). 기준 30초, 상한 30분이고 횟수 제한은 없다. 일시 오류는 기록 나이와 관계없이 계속 다시 보낸다(요구사항 Workout D43·D44).
- full jitter를 쓰는 근거는 S15P31E101-238의 재시도 정책 시뮬레이션이다. 300개 클라이언트, 10초 장애, 초당 50건 처리 서버에서 모든 정책을 최대 6회 시도로 비교했다. 지터 없는 지수 백오프는 회복 직후 처리 한도의 약 11배를 한 번에 보내 최종 성공률이 34%였고, full jitter는 같은 시도 수로 약 1.7배, 85%였다. 이 결과는 정책 사이의 상대 비교이며, 위 수치 자체를 검증한 것은 아니다. 실제 배포 중 장애 길이와 응답 시간 p99를 잰 뒤 `(가정)`을 지운다.
- 이벤트 핸들러의 멱등은 API가 아니라 유일 제약으로 지킨다([스키마 규칙 4장](../design/schema-rules.md)).

## 8. 버전

- `/api/v1` 하나만 둔다. 8주 안에 `v2`를 만들지 않는다 (가정).
- 호환을 깨는 변경은 계약 변경 MR로 서버와 소비 표면을 함께 고친다. 생성 타입이 컴파일 에러로 알려 준다(ADR-0009).
- 필드 추가는 호환 변경이다. 필드 삭제·이름 변경·타입 변경·필수화는 비호환 변경이고 그 API를 쓰는 쪽(Web 트랙 담당, 다른 컨텍스트 관리자)의 리뷰가 필수다(Git 컨벤션 4장).
- 응답 enum에 값을 추가하는 것은 비호환 변경이다. 폰의 생성 DTO는 계약에 없는 enum 값을 읽지 못해 그 응답 전체를 실패로 처리하므로,
  설치된 이전 앱에서 해당 화면이 동작하지 않는다. 값을 추가하는 MR은 위와 같이 그 API를 쓰는 쪽의 리뷰를 받고, 폰이 새 값을 받을 수 있게 된 뒤에 배포한다.

## 9. SSE (RAG 채팅만)

- Spring은 내부 `POST /ai/chat`에 `question`, 요청 UUID와 남은 시간(최대 120초)을 보낸다. 질문은 양 끝 공백을 제거한 뒤 1~1,000자다.
- FastAPI는 주장과 직접 인용을 검증한 뒤 `claim`을 전송한다. 정상 종료는 `done`, 일부 주장 전송 후 실패는 `error`다. 첫 유효 프레임 전 실패는 HTTP JSON 오류다. [내부 채팅 계약](ai-chat.md)을 따른다.
- 회원용 경로는 `POST /api/v1/coaching/chat/stream`이다. 기존 Bearer 인증·온보딩 검사를 적용하며 question만 받는다. SSE는 JSON 공통 포장 대신 검증된 `claim`·`done`·`error` 프레임을 중계한다. 첫 프레임 전 오류는 공통 `ApiResponse` JSON이다. 상태 문자열은 내부 계약의 `answered`·`insufficient_evidence`·`out_of_scope`를 보존한다.
- 응답은 `Cache-Control: no-store`, `X-Accel-Buffering: no`다. 기존 nginx의 `/api/chat/stream` 전용 location을 사용하지 않는다. 질문·대화 저장과 자동 재전송은 하지 않는다. 연결 단절이 Servlet I/O에서 확인되면 내부 호출을 취소하며, 응답 전 대기에서도 전체 120초 기한을 유지한다. 실제 프록시 경유 검증은 별도 배포 환경에서 수행한다.

## 10. FCM 페이로드

- data 메시지만 쓰고 페이로드는 최소: `type`(가정: `STREAK_REMINDER`, `LAST_MEAL`, `WEEKLY_REPORT`)과 관련 `id`. 본문 텍스트를 넣지 않고 클라이언트가 REST로 재조회한다(ADR-0013).
- 마지막 끼니와 기존 알림은 서버가 제목·본문을 싣는다(S15P31E101-362·460·476). 새 뱃지 알림은 키 `BADGE:<뱃지 ID>`, 본문은 뱃지 이름, 추가 데이터는 `badgeId`다(S15P31E101-616).
- 보낸 알림은 서버가 알림함(`/api/v1/members/me/notifications`)에 남긴다. 폰은 알림함에서 같은 `type`과 추가 데이터로 화면을 연다(S15P31E101-603).
- FCM 발송은 `infrastructure/fcm`이 맡는다. 발송 조건은 해당 알림을 소유한 컨텍스트가 판단한다. 23시 식사 기록 리마인드는 Meal이 맡는다([ADR-0022](../adr/0022-notification-trigger-by-data-owner.md)).

## 11. 클라이언트 규칙

- 웹·Android는 `generated/` 타입만 쓴다. 수동 DTO 금지. 생성 파일은 MR 마지막 커밋에서 재생성한다(ADR-0009).
- 웹 `request<T>()`는 2xx가 아니면 `ApiError(status, body)`를 던진다. 호출 측은 `body.error.code`로 분기한다.
- 오프라인 운동 기록은 REQ-WORKOUT-20을 따른다. 워치 기록의 REQ-WORKOUT-18·19는 폐기했다(2026-11-02, S15P31E101-444). 네트워크가 없으면 식사는 기록하지 않는다(REQ-MEAL-13). 다른 동작의 네트워크 오류는 안내 메시지로 알린다. 자동 재시도는 7장의 화면 요청·백그라운드 전송 규칙을 따른다. 로컬 보관과 서버 저장의 기술 범위는 [ADR-0014](../adr/0014-offline-meal-and-current-product-scope.md)와 [ADR-0023](../adr/0023-phone-offline-write-workout-only.md)을 따른다.

## 12. Spring ↔ FastAPI 내부 호출

- 경로 `/ai/**`. 계약은 FastAPI 내장 OpenAPI → `contracts/ai-openapi.json`. `ai/app/schemas` 변경은 AI·ML 트랙 담당과 그 기능을 쓰는 컨텍스트 관리자의 리뷰 필수.
- 호출은 `infrastructure/ai`의 서비스 인터페이스로만 한다. 도메인 코드가 HTTP 클라이언트를 직접 쓰지 않는다(ADR-0007).
- 타임아웃 (가정): vision 10초, plan·meal 30초, 설문 기반 루틴 추천(`/ai/routine/recommendation`) 55초(`kkugi.ai.routine-recommendation-read-timeout`. FastAPI는 검사 위반 때 LLM을 한 번 더 불러 최대 약 60초가 걸릴 수 있다. 그래도 nginx `/api/`의 60초보다 짧게 둔다. 앱이 시간 초과를 보면 Spring도 결과를 버려 횟수를 세지 않게 하기 위해서다. S15P31E101-574·573), 마지막 끼니 30초(`kkugi.ai.last-meal-read-timeout`), 관리자 모델 화면의 인식 서버 상태 `/ai/health` 3초(`kkugi.ai.health-read-timeout`. 실패하면 서빙 정보만 비우고 목록은 보인다, S15P31E101-655), 주간 목표 조정 10초(`kkugi.ai.plan-read-timeout`. 순수 계산이라 빠르고, 배치가 회원마다 기다리므로 짧게 둔다, S15P31E101-498), 주간 리포트 코멘트 65초(FastAPI가 숫자 위반 때 Claude를 한 번 더 부르므로 30초×2+여유, S15P31E101-460), chat 스트림 120초. 설정값으로 둔다. 음식 사진 인식은 `kkugi.ai.connect-timeout` 기본 2초와 `kkugi.ai.vision-read-timeout` 기본 10초를 사용하고, 주소는 `AI_BASE_URL`로 받는다(S15P31E101-174).
- 음식 상자 탐지(S15P31E101-661): Spring은 `kkugi.ai.vision-detect-enabled`(환경 변수 `AI_VISION_DETECT_ENABLED`, 기본 false)가 켜져 있을 때만 `/ai/vision`에 `detect=true`를 보낸다. FastAPI는 그때만 `regions`(영역 번호, 상자, 후보 1~3개)를 함께 돌려주고, `detect`가 없으면 응답이 전과 같다. 상자가 1개 이하이거나, 탐지 모델이 없거나, 다른 탐지 요청이 돌고 있으면 상자 없는 사진 전체 영역 하나를 돌려준다. FastAPI는 요청 하나에 7초 예산을 두고, 다음 크롭을 분류하면 넘을 것 같을 때 남은 상자를 버린다. 남은 영역이 2개 미만이면 사진 전체 영역 하나로 돌려준다. 이 예산은 크롭을 더 시작할지 정하는 기준이라, 탐지 자체가 느리면 응답이 7초를 넘을 수 있다. vision 읽기 제한 10초는 그대로 둔다. Spring은 영역이 6개를 넘거나 상자가 잘못된 응답을 `INVALID_RESPONSE`로 처리한다.
- FastAPI의 오류 본문(`detail`)을 그대로 밖으로 내보내지 않는다. 도메인별 폴백 또는 도메인 오류 코드로 바꾼다(요구사항 REQ-MEAL-02, REQ-COACH-02).
- FastAPI는 업무 DB에 쓰지 않는다. 필요한 데이터는 요청 본문으로 넘긴다(ADR-0011).

## 13. springdoc 작성 규칙

생성 타입의 품질은 어노테이션이 정한다(contracts/README).

- 컨트롤러마다 `@Tag(name = "도메인")`. 메서드마다 `@Operation(summary = "한 줄")` (가정).
- 응답 DTO 필드에 `@Schema(description, nullable, requiredMode)`. nullable과 enum을 빠뜨리지 않는다.
- enum 필드는 Java enum 타입으로 선언해 OpenAPI `enum`으로 나가게 한다. 문자열로 두지 않는다.
- 오류 응답은 공통 `ApiResponse<Void>`로 문서화한다. 엔드포인트별 오류 코드 목록은 `@Operation(description)`에 적는다.
- `GET /v3/api-docs`가 곧 계약이다. 로컬에서 `./gradlew bootRun` 뒤 확인한다. CI(`verify-backend`)가 계약을 다시 생성해 커밋된 `contracts/openapi.json`과 같은지 검사한다(contracts/README, S15P31E101-273).

## 14. 변경 절차

1. 이 문서를 고친다. 코드에 있는 항목이면 `global/`도 같은 MR에서 고친다(공통 경로, 백엔드 공통 담당 승인).
2. backend 엄격 판정(트리거 1·8). 공통 규약은 웹과 모든 컨텍스트가 따르므로 Web 트랙 담당과 영향받는 컨텍스트 관리자를 리뷰어에 넣는다(Git 컨벤션 4장).
3. 생성 타입을 MR 마지막 커밋에서 재생성한다.

## 15. 미결

| 항목 | 결정자 | 기한 |
|---|---|---|
| 리소스 단수·복수형과 스캐폴드 템플릿 처리 | 백엔드 공통 | 기한 지남(1주차). 재지정 필요 |
| 인증 방식과 전달 방식(헤더 / 쿠키) | 백엔드 공통·Member 관리자 | JWT + Bearer 헤더로 정했다([ADR-0019](../adr/0019-jwt-resource-server-auth.md), 2026-10-15 제안, 2026-10-22 채택) |
| SSE 경로 접두사와 nginx 설정 | 인프라·백엔드 공통 | RAG 스토리 전 |
| 페이징 방식(offset / 날짜 범위) | 백엔드 공통·Web 트랙 | 2주차 |
| 시각 포맷(오프셋 포함 여부) | 백엔드 공통·Android 공통 | 기한 지남(1주차). 재지정 필요 |
| 타인 리소스 404 vs 403 | 백엔드 공통 | 기한 지남(1주차). 재지정 필요 |
| 멀티파트 파트 이름과 크기 상한 | 백엔드 공통·Android 공통 | 2주차 |
| 클라이언트 요청별 타임아웃(Android·웹). 화면 요청의 전체 대기 상한이 이 값에 달려 있다(7장) | 백엔드 공통·Android 공통·Web 트랙 | 응답 시간 p99 측정 뒤 |
