package com.ssafy.kkugi.domain.meal.application;

/**
 * 클라이언트가 본 식사 버전과 지금 버전이 달라 수정·삭제를 적용하지 못했다. HTTP 경계에서 409 {@code MEAL_VERSION_CONFLICT}와 현재 상태를 담아
 * 응답한다(docs/design/models/meal.md 7장).
 */
public class MealVersionConflictException extends RuntimeException {

    private final long version;
    private final boolean deleted;
    private final ChangedMeal current;

    public MealVersionConflictException(long version, boolean deleted, ChangedMeal current) {
        super("다른 요청이 이미 이 식사를 바꿨다. 다시 읽어 보내야 한다");
        this.version = version;
        this.deleted = deleted;
        this.current = current;
    }

    public long version() {
        return version;
    }

    public boolean deleted() {
        return deleted;
    }

    /** 지우지 않은 식사면 현재 값이고, 지운 식사면 없다. */
    public ChangedMeal current() {
        return current;
    }
}
