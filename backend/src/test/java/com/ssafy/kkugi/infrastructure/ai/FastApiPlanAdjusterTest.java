package com.ssafy.kkugi.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.ssafy.kkugi.domain.coaching.application.AdjustOutcome;
import com.ssafy.kkugi.domain.coaching.application.PlanAdjuster;
import com.ssafy.kkugi.domain.coaching.model.EstimateState;
import com.ssafy.kkugi.domain.coaching.model.Gender;
import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.global.properties.AiProperties;
import com.sun.net.httpserver.HttpServer;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

// 플랜 S15P31E101-498 T10. 496 계약의 필드 이름으로 보내고, 실패는 오류 본문 없이 Failed로 바꾼다.
class FastApiPlanAdjusterTest {

    private static final String BASE_URL = "http://ai.test";

    private static final PlanAdjuster.Request REQUEST =
            new PlanAdjuster.Request(
                    new EstimateState(2000.0, 90000.0),
                    new BigDecimal("1668.0"),
                    new PlanAdjuster.Profile(
                            Gender.FEMALE,
                            new BigDecimal("160"),
                            new BigDecimal("60.00"),
                            HealthGoal.LOSE),
                    List.of(new PlanAdjuster.Intake(LocalDate.of(2026, 10, 26), 2150, 3)),
                    List.of(
                            new PlanAdjuster.Weight(
                                    LocalDate.of(2026, 10, 26), new BigDecimal("60.40"))));

    private static final String EXPECTED_BODY =
            """
            {"estimate":{"tdeeKcal":2000.0,"variance":90000.0},"previousTargetKcal":1668.0,
             "profile":{"gender":"FEMALE","heightCm":160,"weightKg":60.00,"healthGoal":"LOSE"},
             "intakes":[{"date":"2026-10-26","kcal":2150,"mealCount":3}],
             "weights":[{"date":"2026-10-26","kg":60.40}]}
            """;

    private static final String ADJUSTED =
            """
            {"outcome":"ADJUSTED","targetKcal":1751.0,
             "estimate":{"tdeeKcal":2081.3,"variance":71300.0},
             "basis":{"avgIntakeKcal":2200,"loggedDays":12,"weighIns":7,"weightKgPerWeek":-0.14,
                      "estimatedTdeeKcal":2081.3,"recommendedKcal":1751.0,"holdReason":null,
                      "goalCheckNeeded":false}}
            """;

    private MockRestServiceServer server;
    private FastApiPlanAdjuster adjuster;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        adjuster = new FastApiPlanAdjuster(builder, properties(BASE_URL));
    }

    @Test
    void 계약의_필드_이름으로_보내고_조정_결과를_돌려준다() {
        server.expect(requestTo(BASE_URL + FastApiPlanAdjuster.PATH))
                .andExpect(method(HttpMethod.POST))
                // 남는 필드가 있으면 FastAPI가 422로 거절하므로 엄격하게 비교한다(리뷰 U12)
                .andExpect(content().json(EXPECTED_BODY, JsonCompareMode.STRICT))
                .andRespond(withSuccess(ADJUSTED, MediaType.APPLICATION_JSON));

        AdjustOutcome outcome = adjuster.adjust(REQUEST);

        assertThat(outcome).isInstanceOf(AdjustOutcome.Adjusted.class);
        AdjustOutcome.Adjusted adjusted = (AdjustOutcome.Adjusted) outcome;
        assertThat(adjusted.targetKcal()).isEqualByComparingTo("1751.0");
        assertThat(adjusted.estimate()).isEqualTo(new EstimateState(2081.3, 71300.0));
        assertThat(adjusted.basis().recommendedKcal()).isEqualByComparingTo("1751.0");
        server.verify();
    }

    @Test
    void 유지_결과는_Held다() {
        server.expect(requestTo(BASE_URL + FastApiPlanAdjuster.PATH))
                .andRespond(
                        withSuccess(
                                ADJUSTED.replace("\"ADJUSTED\"", "\"HELD\"")
                                        .replace(
                                                "\"holdReason\":null",
                                                "\"holdReason\":\"NOT_ENOUGH_RECORDS\""),
                                MediaType.APPLICATION_JSON));

        AdjustOutcome outcome = adjuster.adjust(REQUEST);

        assertThat(outcome).isInstanceOf(AdjustOutcome.Held.class);
        assertThat(((AdjustOutcome.Held) outcome).basis().holdReason())
                .isEqualTo("NOT_ENOUGH_RECORDS");
    }

    @Test
    void 오류_응답은_본문_없이_Failed다() {
        server.expect(requestTo(BASE_URL + FastApiPlanAdjuster.PATH))
                .andRespond(
                        withStatus(HttpStatus.UNPROCESSABLE_ENTITY)
                                .body("{\"detail\":[{\"msg\":\"체중 61.2\"}]}")
                                .contentType(MediaType.APPLICATION_JSON));

        assertThat(adjuster.adjust(REQUEST)).isEqualTo(new AdjustOutcome.Failed("HTTP_422"));
    }

    @Test
    void 목표가_0_이하인_응답은_Failed다() {
        server.expect(requestTo(BASE_URL + FastApiPlanAdjuster.PATH))
                .andRespond(
                        withSuccess(
                                ADJUSTED.replace("\"targetKcal\":1751.0", "\"targetKcal\":0"),
                                MediaType.APPLICATION_JSON));

        assertThat(adjuster.adjust(REQUEST)).isEqualTo(new AdjustOutcome.Failed("BAD_RESPONSE"));
    }

    @Test
    void 서버_오류는_Failed다() {
        server.expect(requestTo(BASE_URL + FastApiPlanAdjuster.PATH))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThat(adjuster.adjust(REQUEST)).isEqualTo(new AdjustOutcome.Failed("HTTP_500"));
    }

    @Test
    void 규칙을_어긴_응답은_Failed다() {
        // 추정 소모가 0 이하면 EstimateState가 만들어지지 않는다
        server.expect(requestTo(BASE_URL + FastApiPlanAdjuster.PATH))
                .andRespond(
                        withSuccess(
                                ADJUSTED.replace("\"tdeeKcal\":2081.3", "\"tdeeKcal\":-1"),
                                MediaType.APPLICATION_JSON));

        assertThat(adjuster.adjust(REQUEST)).isEqualTo(new AdjustOutcome.Failed("BAD_RESPONSE"));
    }

    @Test
    void 시간_초과는_Failed다() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        HttpServer slow = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        slow.createContext(
                FastApiPlanAdjuster.PATH,
                exchange -> {
                    exchange.getRequestBody().readAllBytes();
                    try {
                        release.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    exchange.sendResponseHeaders(500, -1);
                    exchange.close();
                });
        slow.start();
        try {
            FastApiPlanAdjuster real =
                    new FastApiPlanAdjuster(
                            properties("http://127.0.0.1:" + slow.getAddress().getPort()),
                            Duration.ofMillis(300));

            assertThat(real.adjust(REQUEST)).isEqualTo(new AdjustOutcome.Failed("UNREACHABLE"));
        } finally {
            release.countDown();
            slow.stop(0);
        }
    }

    private static AiProperties properties(String baseUrl) {
        return new AiProperties(baseUrl, Duration.ofSeconds(1), Duration.ofSeconds(10));
    }
}
