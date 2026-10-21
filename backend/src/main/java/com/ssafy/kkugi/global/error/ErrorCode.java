package com.ssafy.kkugi.global.error;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/**
 * 공통 오류 코드.
 *
 * <p><b>D(Spring 홈) 확정 전 초안.</b> 도메인별 코드는 각 담당이 이 enum에 추가한다(도메인 전용 예외 클래스는 만들지 않는다). 이름은 {@code
 * ApiResponse.ErrorDetail.code}로 클라이언트에 그대로 나간다.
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

    // 인증(docs/design/auth.md 6장). 보안 필터 단계의 실패는 위의 UNAUTHORIZED·FORBIDDEN을 쓴다
    AUTH_SOCIAL_TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "소셜 로그인 토큰이 유효하지 않다"),
    AUTH_TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "로그인이 만료되었다"),
    AUTH_REFRESH_INVALID(HttpStatus.UNAUTHORIZED, "다시 로그인해야 한다"),

    // Member 온보딩·프로필(docs/design/models/member.md 1.1, Q-MEMBER-04·05·12)
    MEMBER_NICKNAME_LENGTH(HttpStatus.BAD_REQUEST, "닉네임은 2자 이상 12자 이하여야 한다"),
    MEMBER_NICKNAME_CHARACTER(HttpStatus.BAD_REQUEST, "닉네임에 쓸 수 없는 문자가 있다"),
    MEMBER_HEIGHT_OUT_OF_RANGE(HttpStatus.BAD_REQUEST, "키는 100cm 이상 250cm 이하여야 한다"),
    MEMBER_WEIGHT_OUT_OF_RANGE(HttpStatus.BAD_REQUEST, "몸무게는 20kg 이상 300kg 이하여야 한다"),
    MEMBER_BIRTH_DATE_IN_FUTURE(HttpStatus.BAD_REQUEST, "생년월일은 미래일 수 없다"),
    MEMBER_UNDER_MIN_AGE(HttpStatus.BAD_REQUEST, "만 14세 이상만 가입할 수 있다"),
    MEMBER_ALREADY_ONBOARDED(HttpStatus.CONFLICT, "이미 온보딩을 마쳤다"),
    MEMBER_NOT_ONBOARDED(HttpStatus.FORBIDDEN, "온보딩을 먼저 마쳐야 한다"),

    // Coaching 체중 기록(docs/requirements/coaching.md Q-COACH-15)
    WEIGHT_OUT_OF_RANGE(HttpStatus.BAD_REQUEST, "체중은 20kg 이상 300kg 이하여야 한다"),
    WEIGHT_DATE_IN_FUTURE(HttpStatus.BAD_REQUEST, "체중 기록 날짜는 미래일 수 없다"),

    // Meal
    MEAL_EATEN_AT_OUT_OF_RANGE(HttpStatus.BAD_REQUEST, "식사한 시각은 오늘 0시부터 지금까지만 정할 수 있다"),
    MEAL_ITEM_REQUIRED(HttpStatus.BAD_REQUEST, "식사에는 음식이 하나 이상 있어야 한다"),
    MEAL_PAST_DAY_LOCKED(HttpStatus.CONFLICT, "지난 날짜의 식사는 고치거나 지울 수 없다"),
    MEAL_ALREADY_DELETED(HttpStatus.CONFLICT, "이미 지운 식사다"),

    // Workout 루틴(S15P31E101-113). 타인 리소스도 존재하지 않는 것처럼 처리한다
    WORKOUT_ROUTINE_NOT_FOUND(HttpStatus.NOT_FOUND, "루틴을 찾을 수 없다"),
    WORKOUT_ROUTINE_INVALID(HttpStatus.BAD_REQUEST, "루틴 구성이 올바르지 않다"),
    WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE(HttpStatus.BAD_REQUEST, "추가할 수 없는 운동 종목이다");

    private final HttpStatus status;
    private final String message;
}
