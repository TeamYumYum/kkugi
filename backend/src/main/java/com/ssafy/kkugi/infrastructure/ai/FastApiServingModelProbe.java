package com.ssafy.kkugi.infrastructure.ai;

import com.ssafy.kkugi.domain.admin.application.ServingModelProbe;
import com.ssafy.kkugi.global.properties.AiProperties;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * FastAPI {@code GET /ai/health}의 {@code vision_model}(계약 {@code ai/app/schemas/common.py})로 인식 서버가
 * 지금 쓰는 모델을 읽는다(S15P31E101-655). 관리자 모델 화면만 쓰므로 실패하면 빈 값으로 두고 화면은 버전 목록만 보인다.
 */
@Slf4j
@Component
public class FastApiServingModelProbe implements ServingModelProbe {

    static final String PATH = "/ai/health";

    private final RestClient client;

    @Autowired
    public FastApiServingModelProbe(
            AiProperties properties,
            // health는 모델을 다시 읽지 않고 상태만 돌려준다. 관리자 화면을 오래 붙잡지 않게 짧게 둔다(API 규약 12장)
            @Value("${kkugi.ai.health-read-timeout:3s}") Duration readTimeout) {
        this(
                RestClient.builder().requestFactory(requestFactory(properties, readTimeout)),
                properties);
    }

    /** 테스트가 {@code MockRestServiceServer}를 묶은 빌더를 넣는다. */
    FastApiServingModelProbe(RestClient.Builder builder, AiProperties properties) {
        this.client = builder.baseUrl(properties.baseUrl()).build();
    }

    @Override
    public Optional<ServingModel> current() {
        HealthResponse response;
        try {
            response = client.get().uri(PATH).retrieve().body(HealthResponse.class);
        } catch (RestClientException e) {
            log.warn("인식 서버 상태 조회 실패: {}", e.getClass().getSimpleName());
            return Optional.empty();
        }
        if (response == null || response.visionModel() == null) {
            return Optional.empty();
        }
        VisionModelStatus model = response.visionModel();
        return Optional.of(
                new ServingModel(
                        model.name(),
                        model.version(),
                        model.stage(),
                        Boolean.TRUE.equals(model.ready()),
                        sourceOf(model.source())));
    }

    /** FastAPI의 {@code registry}·{@code cache}. 모르는 값은 null이다 */
    private static Source sourceOf(String source) {
        if ("registry".equals(source)) {
            return Source.REGISTRY;
        }
        if ("cache".equals(source)) {
            return Source.CACHE;
        }
        return null;
    }

    private static JdkClientHttpRequestFactory requestFactory(
            AiProperties properties, Duration readTimeout) {
        // FastAPI(uvicorn)는 HTTP/1.1로 부른다. 기본값 HTTP/2는 평문에서 업그레이드 헤더를 보낸다
        HttpClient httpClient =
                HttpClient.newBuilder()
                        .version(HttpClient.Version.HTTP_1_1)
                        .connectTimeout(properties.connectTimeout())
                        .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(readTimeout);
        return factory;
    }

    /** FastAPI {@code HealthResponse}. 모르는 필드는 무시한다. */
    record HealthResponse(
            @com.fasterxml.jackson.annotation.JsonProperty("vision_model")
                    VisionModelStatus visionModel) {}

    record VisionModelStatus(
            String name, String version, String stage, Boolean ready, String source) {}
}
