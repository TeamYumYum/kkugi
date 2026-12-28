package com.ssafy.kkugi.global.error;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/**
 * 공통 오류 코드.
 *
 * <p><b>D(Spring 홈) 확정 전 초안.</b> 공통 단계와 기존 컨텍스트의 코드를 둔다. 이름은 {@code ApiResponse.ErrorDetail.code}로
 * 클라이언트에 그대로 나간다. Meal 업무 예외의 공개 코드와 상태는 HTTP 경계에서 정한다.
 */
@Getter
@RequiredArgsConstructor
public enum ErrorCode {
    INVALID_INPUT(HttpStatus.BAD_REQUEST, "요청 값이 올바르지 않다"),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "인증이 필요하다"),
    FORBIDDEN(HttpStatus.FORBIDDEN, "권한이 없다"),
    NOT_FOUND(HttpStatus.NOT_FOUND, "리소스를 찾을 수 없다"),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "지원하지 않는 메서드다"),
    CONFLICT(HttpStatus.CONFLICT, "현재 상태와 충돌한다"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버 오류가 발생했다"),

    // 요청 본문의 크기와 형식(RFC 9110 15.5.14·15.5.16). 식사 사진 업로드에서 쓰기 시작했다(S15P31E101-174)
    CONTENT_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "요청 본문이 너무 크다"),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "지원하지 않는 형식이다"),

    // 식사 사진 저장소(S3)에 쓰지 못했다. 사진 인식을 남기지 않으므로 다시 보내면 된다(S15P31E101-387)
    MEAL_PHOTO_STORAGE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "사진을 저장하지 못했다"),

    // 인증(docs/design/auth.md 6장). 보안 필터 단계의 실패는 위의 UNAUTHORIZED·FORBIDDEN을 쓴다
    AUTH_SOCIAL_TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "소셜 로그인 토큰이 유효하지 않다"),
    AUTH_TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "로그인이 만료되었다"),
    AUTH_REFRESH_INVALID(HttpStatus.UNAUTHORIZED, "다시 로그인해야 한다"),
    // Play 심사용 테스트 계정의 아이디나 비밀번호가 틀렸다(docs/design/auth.md 5.7)
    AUTH_REVIEW_LOGIN_INVALID(HttpStatus.UNAUTHORIZED, "아이디나 비밀번호가 맞지 않는다"),

    // Member 온보딩·프로필(docs/design/models/member.md 1.1, Q-MEMBER-04·05·12)
    MEMBER_NICKNAME_LENGTH(HttpStatus.BAD_REQUEST, "닉네임은 2자 이상 12자 이하여야 한다"),
    MEMBER_NICKNAME_CHARACTER(HttpStatus.BAD_REQUEST, "닉네임에 쓸 수 없는 문자가 있다"),
    MEMBER_HEIGHT_OUT_OF_RANGE(HttpStatus.BAD_REQUEST, "키는 100cm 이상 250cm 이하여야 한다"),
    MEMBER_WEIGHT_OUT_OF_RANGE(HttpStatus.BAD_REQUEST, "몸무게는 20kg 이상 300kg 이하여야 한다"),
    MEMBER_BIRTH_DATE_IN_FUTURE(HttpStatus.BAD_REQUEST, "생년월일은 미래일 수 없다"),
    MEMBER_UNDER_MIN_AGE(HttpStatus.BAD_REQUEST, "만 14세 이상만 가입할 수 있다"),
    MEMBER_ALREADY_ONBOARDED(HttpStatus.CONFLICT, "이미 온보딩을 마쳤다"),
    MEMBER_NOT_ONBOARDED(HttpStatus.FORBIDDEN, "온보딩을 먼저 마쳐야 한다"),
    // 탈퇴(REQ-MEMBER-10). 다른 기기에 남은 액세스 토큰이 받는다. 클라이언트는 재발급하지 않고 토큰을 지운 뒤 로그인으로
    // 간다(docs/design/auth.md 5.6)
    MEMBER_WITHDRAWN(HttpStatus.UNAUTHORIZED, "탈퇴한 회원이다"),

    // Coaching 마지막 끼니 다시 추천(S15P31E101-513)
    LAST_MEAL_REFRESH_UNAVAILABLE(HttpStatus.CONFLICT, "마지막 끼니를 다시 추천받을 수 없다"),
    LAST_MEAL_REFRESH_IN_PROGRESS(HttpStatus.CONFLICT, "마지막 끼니를 다시 추천하고 있다"),

    // Coaching 체중 기록(docs/requirements/coaching.md Q-COACH-15)
    WEIGHT_OUT_OF_RANGE(HttpStatus.BAD_REQUEST, "체중은 20kg 이상 300kg 이하여야 한다"),
    WEIGHT_DATE_IN_FUTURE(HttpStatus.BAD_REQUEST, "체중 기록 날짜는 미래일 수 없다"),

    // Coaching 주간 운동 목표(REQ-COACH-16, S15P31E101-258)
    WEEKLY_WORKOUT_GOAL_OUT_OF_RANGE(HttpStatus.BAD_REQUEST, "주간 운동 목표는 1회 이상 7회 이하여야 한다"),

    // Workout 루틴(S15P31E101-113). 타인 리소스도 존재하지 않는 것처럼 처리한다
    WORKOUT_ROUTINE_NOT_FOUND(HttpStatus.NOT_FOUND, "루틴을 찾을 수 없다"),
    WORKOUT_ROUTINE_INVALID(HttpStatus.BAD_REQUEST, "루틴 구성이 올바르지 않다"),
    WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE(HttpStatus.BAD_REQUEST, "추가할 수 없는 운동 종목이다"),

    // Workout 일정(S15P31E101-118). 없는 원본을 가리키는 업로드 기록은 별도로 보존한다.
    WORKOUT_SCHEDULE_INVALID(HttpStatus.BAD_REQUEST, "운동 일정 값이 올바르지 않다"),
    WORKOUT_SCHEDULE_NOT_FOUND(HttpStatus.NOT_FOUND, "운동 일정을 찾을 수 없다"),
    WORKOUT_SCHEDULE_ALREADY_COMPLETED(HttpStatus.CONFLICT, "이미 완료 기록이 연결된 운동 일정이다"),

    // Workout 기록 업로드(S15P31E101-116). 같은 clientUuid를 재전송으로 볼 수 없는 경우다(D45·D47)
    WORKOUT_SESSION_CONTENT_CONFLICT(HttpStatus.CONFLICT, "같은 세션 ID로 다른 내용이 이미 저장되어 있다"),
    WORKOUT_SESSION_DELETED(HttpStatus.CONFLICT, "삭제된 운동 기록의 세션 ID다"),
    WORKOUT_SESSION_CLIENT_UUID_CONFLICT(HttpStatus.CONFLICT, "다른 회원이 사용한 세션 ID다"),

    // Workout 기록 조회(S15P31E101-101). 타인·삭제 표식 기록도 없는 기록처럼 처리한다
    WORKOUT_SESSION_NOT_FOUND(HttpStatus.NOT_FOUND, "운동 기록을 찾을 수 없다"),
    WORKOUT_SESSION_RANGE_INVALID(HttpStatus.BAD_REQUEST, "운동 기록 조회 기간이 올바르지 않다"),

    // Workout AI 루틴 추천(S15P31E101-573). 실패한 추천은 주 5회에 세지 않는다. 다른 회원의 추천도 없는 추천처럼 처리한다
    WORKOUT_AI_RECOMMENDATION_LIMIT_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "이번 주 AI 추천을 모두 받았다"),
    WORKOUT_AI_RECOMMENDATION_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "AI 추천을 지금 만들지 못했다"),
    WORKOUT_AI_RECOMMENDATION_NOT_FOUND(HttpStatus.NOT_FOUND, "AI 추천을 찾을 수 없다"),
    WORKOUT_AI_RECOMMENDATION_IN_PROGRESS(HttpStatus.CONFLICT, "이미 진행 중인 AI 루틴 추천이 있다"),
    // AI 루틴 추천 작업(S15P31E101-807). 다른 회원의 작업도 없는 작업처럼 처리한다
    WORKOUT_AI_RECOMMENDATION_JOB_NOT_FOUND(HttpStatus.NOT_FOUND, "AI 루틴 추천 작업을 찾을 수 없다"),

    // 결제(ADR-0038). 다른 회원의 주문도 없는 주문처럼 처리한다. 승인 거절은 오류가 아니라 주문 상태 FAILED로 알린다
    PAYMENT_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "지금은 결제를 받지 않는다"),
    PAYMENT_ORDER_NOT_FOUND(HttpStatus.NOT_FOUND, "주문을 찾을 수 없다"),
    PAYMENT_AMOUNT_MISMATCH(HttpStatus.BAD_REQUEST, "결제 금액이 주문과 다르다"),
    PAYMENT_ORDER_CONFLICT(HttpStatus.CONFLICT, "다른 내용으로 이미 처리한 주문이다"),
    PAYMENT_WEBHOOK_REJECTED(HttpStatus.UNAUTHORIZED, "웹훅 서명을 확인할 수 없다"),

    // Admin 검수(S15P31E101-204). 쌍 하나에 검수 결과 하나이고 바꾸지 않는다(Q-ADMIN-05)
    ADMIN_ALREADY_REVIEWED(HttpStatus.CONFLICT, "이미 검수한 쌍이다"),
    // Admin 모델 버전 승격(S15P31E101-655). MLflow 레지스트리에 닿지 못했거나, 승격할 수 없는 stage이거나, 화면이 본 뒤 Production이
    // 바뀌었다
    ADMIN_MODEL_REGISTRY_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "모델 정보를 불러올 수 없다"),
    ADMIN_MODEL_VERSION_NOT_PROMOTABLE(
            HttpStatus.CONFLICT, "Staging이나 Archived 버전만 Production으로 올릴 수 있다"),
    ADMIN_MODEL_PRODUCTION_CHANGED(HttpStatus.CONFLICT, "다른 관리자가 먼저 Production을 바꿨다"),

    // 목표 칼로리 다시 계산·직접 수정(S15P31E101-499). 계산 서버가 실패하면 목표와 재계산 대기를 그대로 두므로 다시 보내면 된다(REQ-COACH-02)
    COACHING_RECALC_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "목표 칼로리를 지금 다시 계산하지 못했다"),
    COACHING_TARGET_OUT_OF_RANGE(
            HttpStatus.BAD_REQUEST, "목표 칼로리는 추천값의 80% 이상 120% 이하이고 성별 하한 이상이어야 한다");

    private final HttpStatus status;
    private final String message;
}
