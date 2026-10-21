package com.ssafy.kkugi.global.error;

import lombok.Getter;

/**
 * {@link ErrorCode}를 담는 공통 비즈니스 예외. Meal 업무 실패는 Meal model의 구체 예외 타입으로 구별한다.
 *
 * <p><b>D(Spring 홈) 확정 전 초안.</b>
 */
@Getter
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;

    public BusinessException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
    }

    public BusinessException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }
}
