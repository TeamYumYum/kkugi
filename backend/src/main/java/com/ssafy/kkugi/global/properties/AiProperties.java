package com.ssafy.kkugi.global.properties;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * FastAPI 호출 설정 {@code kkugi.ai.*}(API 규약 12장). FastAPI는 외부에 열지 않고 Spring {@code
 * infrastructure/ai}만 부른다(ADR-0011).
 *
 * @param baseUrl FastAPI 주소. compose는 {@code AI_BASE_URL}로 넘긴다
 * @param connectTimeout 연결 타임아웃. 기본 2초
 * @param visionReadTimeout 사진 인식 응답 타임아웃. 기본 10초(규약 12장 가정, Q-NF-01 미결). 지나면 인식 실패로 남기고 늦게 온 결과는 읽지
 *     않는다(Q-MEAL-18)
 */
@ConfigurationProperties(prefix = "kkugi.ai")
public record AiProperties(
        @DefaultValue("http://localhost:8000") String baseUrl,
        @DefaultValue("2s") Duration connectTimeout,
        @DefaultValue("10s") Duration visionReadTimeout,
        @DefaultValue("30s") Duration lastMealReadTimeout) {
    @org.springframework.boot.context.properties.bind.ConstructorBinding
    public AiProperties {}

    /** 기존 사진 인식 호출자의 생성 방식을 유지한다. */
    public AiProperties(String baseUrl, Duration connectTimeout, Duration visionReadTimeout) {
        this(baseUrl, connectTimeout, visionReadTimeout, Duration.ofSeconds(30));
    }
}
