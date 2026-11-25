package com.ssafy.kkugi.domain.meal.application;

/**
 * 멱등 키로 식사 수정·삭제를 시작한 결과. 이미 성공한 같은 요청이면 {@code replay}에 처음 응답이 있다. 아니면 {@code lease}로 쓰기를 이어 가고,
 * 완료와 취소에도 같은 값을 넘긴다. 키 없이 보낸 요청이면 둘 다 없다.
 *
 * @param replay 다시 돌려줄 처음 응답. 삭제는 {@link Boolean#TRUE}다
 * @param lease 시작 줄을 차지한 요청. 시작 시각이 채워져 있다
 */
public record MealIdempotencyBegin<T>(T replay, MealIdempotencyRequest lease) {

    static <T> MealIdempotencyBegin<T> replayOf(T replay) {
        return new MealIdempotencyBegin<>(replay, null);
    }

    static <T> MealIdempotencyBegin<T> started(MealIdempotencyRequest lease) {
        return new MealIdempotencyBegin<>(null, lease);
    }

    public boolean replayed() {
        return replay != null;
    }
}
