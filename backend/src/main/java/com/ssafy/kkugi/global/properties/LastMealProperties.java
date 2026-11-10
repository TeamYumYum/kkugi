package com.ssafy.kkugi.global.properties;

import java.time.Duration;
import java.time.LocalTime;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 마지막 끼니 배치의 한국 기준 시각과 재시도 설정(S15P31E101-476 D1). {@code maxRemainingKcal}은 추천할 수 있는 남은 열량(목표 −
 * 섭취)의 상한이다. 이보다 많이 남으면 추천하지 않는다(S15P31E101-510).
 */
@ConfigurationProperties("kkugi.coaching.last-meal")
public record LastMealProperties(
        @DefaultValue("17:00") LocalTime startTime,
        @DefaultValue("10m") Duration retryInterval,
        @DefaultValue("4") int maxAttempts,
        @DefaultValue("30") int candidateLimit,
        @DefaultValue("1000") int maxRemainingKcal,
        @DefaultValue("2") int maxRefreshes,
        @DefaultValue("2m") Duration refreshTimeout,
        @DefaultValue("300") int lightDinnerKcal) {
    public LastMealProperties(
            LocalTime startTime,
            Duration retryInterval,
            int maxAttempts,
            int candidateLimit,
            int maxRemainingKcal) {
        this(
                startTime,
                retryInterval,
                maxAttempts,
                candidateLimit,
                maxRemainingKcal,
                2,
                Duration.ofMinutes(2));
    }

    public LastMealProperties(
            LocalTime startTime,
            Duration retryInterval,
            int maxAttempts,
            int candidateLimit,
            int maxRemainingKcal,
            int maxRefreshes,
            Duration refreshTimeout) {
        this(
                startTime,
                retryInterval,
                maxAttempts,
                candidateLimit,
                maxRemainingKcal,
                maxRefreshes,
                refreshTimeout,
                300);
    }

    @org.springframework.boot.context.properties.bind.ConstructorBinding
    public LastMealProperties {
        if (startTime == null
                || retryInterval == null
                || retryInterval.isZero()
                || retryInterval.isNegative()
                || maxAttempts < 1
                || candidateLimit < 1
                || candidateLimit > 50
                || maxRemainingKcal < 1
                || lightDinnerKcal < 1
                || maxRefreshes < 0
                || refreshTimeout == null
                || refreshTimeout.isZero()
                || refreshTimeout.isNegative()) {
            throw new IllegalArgumentException("Invalid last meal configuration");
        }
    }
}
