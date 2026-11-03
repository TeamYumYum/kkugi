package com.ssafy.kkugi.global.properties;

import java.time.Duration;
import java.time.LocalTime;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** 마지막 끼니 배치의 한국 기준 시각과 재시도 설정(S15P31E101-476 D1). */
@ConfigurationProperties("kkugi.coaching.last-meal")
public record LastMealProperties(
        @DefaultValue("17:00") LocalTime startTime,
        @DefaultValue("10m") Duration retryInterval,
        @DefaultValue("4") int maxAttempts,
        @DefaultValue("30") int candidateLimit) {
    public LastMealProperties {
        if (startTime == null
                || retryInterval == null
                || retryInterval.isZero()
                || retryInterval.isNegative()
                || maxAttempts < 1
                || candidateLimit < 1
                || candidateLimit > 50) {
            throw new IllegalArgumentException("Invalid last meal configuration");
        }
    }
}
