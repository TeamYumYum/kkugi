package com.ssafy.kkugi.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.ssafy.kkugi.domain.coaching.application.WeeklyReportCommentWriter;
import com.ssafy.kkugi.domain.coaching.application.WeeklyReportCommentWriter.CommentFailure;
import com.ssafy.kkugi.domain.coaching.application.WeeklyReportCommentWriter.Request;
import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.DietLevel;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.Macro;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.WeightTrend;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.WorkoutLevel;
import com.ssafy.kkugi.global.properties.AiProperties;
import com.sun.net.httpserver.HttpServer;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

// 플랜 S15P31E101-460 T17·T18. 459 계약의 필드 이름 그대로 보내고, 실패는 원인 본문 없이 CommentFailure로 바꾼다.
class WeeklyReportCommentClientTest {

    private static final String BASE_URL = "http://ai.test";

    private static final Request REQUEST =
            new Request(
                    7,
                    false,
                    HealthGoal.LOSE,
                    new WeeklyReportCommentWriter.Diet(5, 4, 1820, 1900, DietLevel.FAIR),
                    new WeeklyReportCommentWriter.Nutrients(
                            new BigDecimal("104.0"),
                            new BigDecimal("72.0"),
                            new BigDecimal("95.0"),
                            Macro.PROTEIN),
                    new WeeklyReportCommentWriter.Workout(null, null, WorkoutLevel.NO_GOAL),
                    new WeeklyReportCommentWriter.Weight(
                            new BigDecimal("72.40"),
                            new BigDecimal("71.90"),
                            new BigDecimal("-0.50"),
                            WeightTrend.DOWN));

    private static final String EXPECTED_BODY =
            """
            {"periodDays":7,"firstWeek":false,"healthGoal":"LOSE",
             "diet":{"loggedDays":5,"achievedDays":4,"avgIntakeKcal":1820,"avgTargetKcal":1900,"level":"FAIR"},
             "nutrients":{"carbRate":104.0,"proteinRate":72.0,"fatRate":95.0,"weakest":"PROTEIN"},
             "workout":{"countedCount":null,"targetCount":null,"level":"NO_GOAL"},
             "weight":{"firstKg":72.40,"lastKg":71.90,"changeKg":-0.50,"trend":"DOWN"}}
            """;

    private MockRestServiceServer server;
    private WeeklyReportCommentClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new WeeklyReportCommentClient(builder, properties(BASE_URL));
    }

    // T17
    @Test
    void 계약의_필드_이름으로_보내고_문장을_돌려준다() {
        server.expect(requestTo(BASE_URL + "/ai/weekly-report/comment"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json(EXPECTED_BODY, true))
                .andRespond(
                        withSuccess(
                                "{\"comment\":\" 식단을 잘 지켰어요. 단백질을 더 챙겨 봐요. \"}",
                                MediaType.APPLICATION_JSON));

        assertThat(client.write(REQUEST)).isEqualTo("식단을 잘 지켰어요. 단백질을 더 챙겨 봐요.");
        server.verify();
    }

    // T18
    @Test
    void 숫자를_지우지_못한_502는_원인_본문_없이_실패다() {
        server.expect(requestTo(BASE_URL + "/ai/weekly-report/comment"))
                .andRespond(
                        withStatus(HttpStatus.BAD_GATEWAY)
                                .body("{\"detail\":\"Claude 내부 사유 72%\"}")
                                .contentType(MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.write(REQUEST))
                .isInstanceOf(CommentFailure.class)
                .hasMessage("HTTP 502")
                .hasMessageNotContaining("Claude");
    }

    @Test
    void 빈_문장은_실패다() {
        server.expect(requestTo(BASE_URL + "/ai/weekly-report/comment"))
                .andRespond(withSuccess("{\"comment\":\"  \"}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.write(REQUEST)).isInstanceOf(CommentFailure.class);
    }

    // T18. 실제 소켓으로 읽기 타임아웃을 확인한다
    @Test
    void 읽기_타임아웃이_지나면_실패다() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        HttpServer slow = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        slow.createContext(
                "/ai/weekly-report/comment",
                exchange -> {
                    exchange.getRequestBody().readAllBytes();
                    try {
                        release.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    byte[] body = "{\"comment\":\"늦은 문장\"}".getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                    exchange.close();
                });
        slow.start();
        try {
            WeeklyReportCommentClient real =
                    new WeeklyReportCommentClient(
                            properties("http://127.0.0.1:" + slow.getAddress().getPort()),
                            Duration.ofMillis(300));

            assertThatThrownBy(() -> real.write(REQUEST)).isInstanceOf(CommentFailure.class);
        } finally {
            release.countDown();
            slow.stop(0);
        }
    }

    // 리뷰 V6: FastAPI가 숫자 위반 때 Claude(30초)를 한 번 더 부르므로 읽기 타임아웃 기본값은 65초다
    @Test
    void 읽기_타임아웃_기본값은_65초다() throws Exception {
        Value value =
                WeeklyReportCommentClient.class
                        .getConstructor(AiProperties.class, Duration.class)
                        .getParameters()[1]
                        .getAnnotation(Value.class);

        assertThat(value.value()).isEqualTo("${kkugi.ai.weekly-report-read-timeout:65s}");
    }

    private static AiProperties properties(String baseUrl) {
        return new AiProperties(baseUrl, Duration.ofSeconds(1), Duration.ofSeconds(10));
    }
}
