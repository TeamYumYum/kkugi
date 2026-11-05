package com.ssafy.kkugi.infrastructure.ai;

import com.ssafy.kkugi.domain.coaching.application.AdjustOutcome;
import com.ssafy.kkugi.domain.coaching.application.PlanAdjuster;
import com.ssafy.kkugi.domain.coaching.model.AdjustmentBasis;
import com.ssafy.kkugi.domain.coaching.model.EstimateState;
import com.ssafy.kkugi.global.properties.AiProperties;
import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/**
 * FastAPI {@code POST /ai/plan/weekly-adjust}(계약 {@code ai/app/schemas/plan.py}, S15P31E101-496)로
 * 주간 목표 조정을 계산한다(S15P31E101-498 D1).
 *
 * <p>시간 초과, 연결 실패, FastAPI의 오류 응답, 해석할 수 없는 응답은 모두 {@link AdjustOutcome.Failed}로 바꾼다. 오류 본문({@code
 * detail})은 담지 않는다(API 규약 12장). 계산은 순수 함수라 빠르므로 읽기 타임아웃 기본값은 10초다({@code
 * kkugi.ai.plan-read-timeout}).
 */
@Component
public class FastApiPlanAdjuster implements PlanAdjuster {

    static final String PATH = "/ai/plan/weekly-adjust";

    private final RestClient client;

    @Autowired
    public FastApiPlanAdjuster(
            AiProperties properties,
            @Value("${kkugi.ai.plan-read-timeout:10s}") Duration readTimeout) {
        this(
                RestClient.builder().requestFactory(requestFactory(properties, readTimeout)),
                properties);
    }

    /** 테스트가 {@code MockRestServiceServer}를 묶은 빌더를 넣는다. */
    FastApiPlanAdjuster(RestClient.Builder builder, AiProperties properties) {
        this.client = builder.baseUrl(properties.baseUrl()).build();
    }

    @Override
    public AdjustOutcome adjust(Request request) {
        Response response;
        try {
            response =
                    client.post()
                            .uri(PATH)
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(request)
                            .retrieve()
                            .body(Response.class);
        } catch (HttpStatusCodeException e) {
            return new AdjustOutcome.Failed("HTTP_" + e.getStatusCode().value());
        } catch (ResourceAccessException e) {
            return new AdjustOutcome.Failed("UNREACHABLE");
        } catch (RuntimeException e) {
            // 응답을 읽지 못했거나 값이 값 객체 규칙(추정 > 0 등)을 어긴 경우
            return new AdjustOutcome.Failed("BAD_RESPONSE");
        }
        if (response == null || response.estimate() == null || response.basis() == null) {
            return new AdjustOutcome.Failed("BAD_RESPONSE");
        }
        return switch (response.outcome()) {
            case "ADJUSTED" ->
                    // 하한과 변화폭은 FastAPI가 지킨다. 여기서는 저장할 수 없는 값(없음, 0 이하)만 막는다(리뷰 U14)
                    response.targetKcal() == null || response.targetKcal().signum() <= 0
                            ? new AdjustOutcome.Failed("BAD_RESPONSE")
                            : new AdjustOutcome.Adjusted(
                                    response.targetKcal(), response.estimate(), response.basis());
            case "HELD" -> new AdjustOutcome.Held(response.estimate(), response.basis());
            case null, default -> new AdjustOutcome.Failed("BAD_RESPONSE");
        };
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

    record Response(
            String outcome, BigDecimal targetKcal, EstimateState estimate, AdjustmentBasis basis) {}
}
