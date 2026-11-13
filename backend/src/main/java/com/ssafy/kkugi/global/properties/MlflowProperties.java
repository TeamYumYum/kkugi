package com.ssafy.kkugi.global.properties;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * MLflow 모델 레지스트리 호출 설정 {@code kkugi.mlflow.*}(S15P31E101-655). MLflow는 외부에 열지 않고 Spring이 관리자 화면 대신
 * 부른다(ADR-0011).
 *
 * @param trackingUri MLflow 주소. compose는 ai와 같은 {@code MLFLOW_TRACKING_URI}를 넘긴다
 * @param modelName 다루는 등록 모델 이름. 요청으로 바꾸지 못한다. 비어 있으면 {@code nyamnyam-vision}이다
 * @param connectTimeout 연결 타임아웃. 기본 2초
 * @param readTimeout 응답 타임아웃. 기본 5초
 */
@ConfigurationProperties(prefix = "kkugi.mlflow")
public record MlflowProperties(
        @DefaultValue("http://localhost:5000") String trackingUri,
        @DefaultValue(MlflowProperties.DEFAULT_MODEL_NAME) String modelName,
        @DefaultValue("2s") Duration connectTimeout,
        @DefaultValue("5s") Duration readTimeout) {

    public static final String DEFAULT_MODEL_NAME = "nyamnyam-vision";

    public MlflowProperties {
        // compose는 ai와 같이 빈 VISION_MODEL_NAME을 넘길 수 있다. 빈 이름으로 레지스트리를 찾지 않는다
        if (modelName == null || modelName.isBlank()) {
            modelName = DEFAULT_MODEL_NAME;
        }
    }
}
