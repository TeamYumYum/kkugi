package com.ssafy.kkugi.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

import com.ssafy.kkugi.domain.coaching.application.LastMealSuggester.*;
import com.ssafy.kkugi.global.properties.AiProperties;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.*;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class FastApiLastMealSuggesterTest {
    private MockRestServiceServer server;
    private FastApiLastMealSuggester client;
    private static final Request REQUEST =
            FakeLastMealSuggesterTest.request(
                    List.of(FakeLastMealSuggesterTest.candidate(10, 150)));

    @BeforeEach
    void setup() {
        var builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client =
                new FastApiLastMealSuggester(
                        builder,
                        new AiProperties(
                                "http://ai.test", Duration.ofSeconds(2), Duration.ofSeconds(10)));
    }

    @Test
    void successUsesExactSnakeCaseAndIntegerBounds() {
        server.expect(requestTo("http://ai.test/ai/last-meal"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(
                        content()
                                .json(
                                        """
                    {"deficient_nutrients":["PROTEIN"],"kcal_min":201,"kcal_max":600,"health_goal":"MAINTAIN",
                     "candidates":[{"food_id":10,"name":"음식","kcal_per_100g":200,
                     "carbohydrate_g_per_100g":20,"protein_g_per_100g":10,"fat_g_per_100g":5,"serving_grams":150}]}
                    """,
                                        true))
                .andExpect(
                        content().string(org.hamcrest.Matchers.containsString("\"kcal_min\":201")))
                .andExpect(
                        content()
                                .string(
                                        org.hamcrest.Matchers.not(
                                                org.hamcrest.Matchers.containsString("201.0"))))
                .andRespond(
                        withSuccess(
                                """
                    {"food_id":10,"grams":150,"reason":"영양을 채워 봐요.","model":"claude"}
                    """,
                                MediaType.APPLICATION_JSON));
        assertThat(client.suggest(REQUEST))
                .isEqualTo(new Suggested(10, 150, "영양을 채워 봐요.", "claude"));
        server.verify();
    }

    @Test
    void errorResponsesExcludeBody() {
        for (HttpStatus status : List.of(HttpStatus.BAD_GATEWAY, HttpStatus.SERVICE_UNAVAILABLE)) {
            server.reset();
            server.expect(requestTo("http://ai.test/ai/last-meal"))
                    .andRespond(
                            withStatus(status)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .body("{\"detail\":\"private upstream body\"}"));
            Result result = client.suggest(REQUEST);
            assertThat(result).isEqualTo(new Failed(Failure.UNAVAILABLE));
            assertThat(result.toString()).doesNotContain("private upstream body");
            server.verify();
        }
    }

    @Test
    void timeoutReturnsFailure() {
        server.expect(requestTo("http://ai.test/ai/last-meal"))
                .andRespond(withException(new java.net.SocketTimeoutException("private body")));
        assertThat(client.suggest(REQUEST)).isEqualTo(new Failed(Failure.UNAVAILABLE));
        server.verify();
    }

    @Test
    void brokenBodyReturnsFailure() {
        for (String body :
                List.of(
                        "broken",
                        "{}",
                        "{\"food_id\":10,\"grams\":150,\"reason\":\"100 grams\",\"model\":\"m\"}")) {
            server.reset();
            server.expect(requestTo("http://ai.test/ai/last-meal"))
                    .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
            assertThat(client.suggest(REQUEST)).isInstanceOf(Failed.class);
            server.verify();
        }
    }
}
