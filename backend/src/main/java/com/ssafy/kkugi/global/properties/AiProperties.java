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
 * @param routineRecommendationReadTimeout AI 루틴 추천 응답 타임아웃. 기본 55초(S15P31E101-573). 55초 < nginx
 *     {@code /api/} proxy_read_timeout 60초 < 앱 70초다. Spring이 늘 먼저 포기하므로, 앱이 시간 초과를 본 요청은 행을 남기거나
 *     횟수를 세지 않는다. 더 늦게 온 AI 결과는 버리고 503으로 답하며 세지 않는다
 * @param visionDetectEnabled 켜면 사진 인식 요청에 {@code detect=true}를 보내 음식 상자별 영역을 받는다. 기본
 *     꺼짐(S15P31E101-661). 운영 지연을 확인하기 전에 회원에게 탐지가 나가지 않게 하는 스위치이며 compose가 {@code
 *     AI_VISION_DETECT_ENABLED}로 넘긴다
 */
@ConfigurationProperties(prefix = "kkugi.ai")
public record AiProperties(
        @DefaultValue("http://localhost:8000") String baseUrl,
        @DefaultValue("2s") Duration connectTimeout,
        @DefaultValue("10s") Duration visionReadTimeout,
        @DefaultValue("30s") Duration lastMealReadTimeout,
        @DefaultValue("55s") Duration routineRecommendationReadTimeout,
        @DefaultValue("false") boolean visionDetectEnabled) {
    @org.springframework.boot.context.properties.bind.ConstructorBinding
    public AiProperties {}

    /** 탐지 스위치를 모르는 호출자의 생성 방식을 유지한다. 탐지는 꺼진다. */
    public AiProperties(
            String baseUrl,
            Duration connectTimeout,
            Duration visionReadTimeout,
            Duration lastMealReadTimeout,
            Duration routineRecommendationReadTimeout) {
        this(
                baseUrl,
                connectTimeout,
                visionReadTimeout,
                lastMealReadTimeout,
                routineRecommendationReadTimeout,
                false);
    }

    /** 기존 사진 인식 호출자의 생성 방식을 유지한다. */
    public AiProperties(String baseUrl, Duration connectTimeout, Duration visionReadTimeout) {
        this(baseUrl, connectTimeout, visionReadTimeout, Duration.ofSeconds(30));
    }

    /** 기존 마지막 끼니 호출자의 생성 방식을 유지한다. */
    public AiProperties(
            String baseUrl,
            Duration connectTimeout,
            Duration visionReadTimeout,
            Duration lastMealReadTimeout) {
        this(
                baseUrl,
                connectTimeout,
                visionReadTimeout,
                lastMealReadTimeout,
                Duration.ofSeconds(55));
    }
}
