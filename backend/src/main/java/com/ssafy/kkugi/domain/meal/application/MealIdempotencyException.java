package com.ssafy.kkugi.domain.meal.application;

/** 식사 수정·삭제의 멱등 키를 이번 요청에 쓸 수 없다. HTTP 경계에서 409로 알린다. */
public sealed class MealIdempotencyException extends RuntimeException {

    private final String code;

    private MealIdempotencyException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }

    /** 같은 키로 다른 본문을 보냈다. */
    public static final class KeyReused extends MealIdempotencyException {
        public KeyReused() {
            super("IDEMPOTENCY_KEY_CONFLICT", "같은 멱등 키로 다른 요청을 보낼 수 없다");
        }
    }

    /** 같은 키의 앞 요청이 아직 끝나지 않았다. */
    public static final class InProgress extends MealIdempotencyException {
        public InProgress() {
            super("IDEMPOTENCY_KEY_IN_PROGRESS", "같은 멱등 키의 요청이 아직 처리 중이다");
        }
    }
}
