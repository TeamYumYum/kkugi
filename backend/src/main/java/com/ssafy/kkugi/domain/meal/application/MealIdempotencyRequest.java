package com.ssafy.kkugi.domain.meal.application;

import java.time.LocalDateTime;

/**
 * 클라이언트가 보낸 식사 수정·삭제 멱등 키와, 이번 요청 본문의 지문.
 *
 * @param leaseStartedAt 이 요청이 시작 줄을 차지한 시각. 시작 줄의 {@code created_at}과 같으며, 완료와 취소가 아직 자기 줄인지 확인하는
 *     표(fencing token)다. {@link MealIdempotencyService}가 시작할 때 채우고, 그 전에는 없다
 */
public record MealIdempotencyRequest(String key, String fingerprint, LocalDateTime leaseStartedAt) {

    public MealIdempotencyRequest(String key, String fingerprint) {
        this(key, fingerprint, null);
    }

    MealIdempotencyRequest withLease(LocalDateTime startedAt) {
        return new MealIdempotencyRequest(key, fingerprint, startedAt);
    }
}
