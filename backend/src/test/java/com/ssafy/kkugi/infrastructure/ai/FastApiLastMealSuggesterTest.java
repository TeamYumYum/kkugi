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
    private static final Request REQUEST = FakeLastMealSuggesterTest.request();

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
    void sendsOnlyServerOptionsAndAcceptsIdOrNull() {
        for (String id : new String[] {"\"1\"", "null"}) {
            server.reset();
            server.expect(requestTo("http://ai.test/ai/last-meal"))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(
                            content()
                                    .json(
                                            """
                    {"deficient_nutrients":["PROTEIN"],"health_goal":"MAINTAIN","light_dinner":false,
                     "options":[{"option_id":"1","kcal":300,"foods":[{"name":"음식","grams":150,"count":null}]}]}
                    """,
                                            true))
                    .andRespond(
                            withSuccess(
                                    "{\"option_id\":" + id + ",\"model\":\"claude\"}",
                                    MediaType.APPLICATION_JSON));
            assertThat(client.suggest(REQUEST))
                    .isEqualTo(new Suggested(id.equals("null") ? null : "1", "claude"));
            server.verify();
        }
    }

    @Test
    void rejectsUnknownOption() {
        server.expect(requestTo("http://ai.test/ai/last-meal"))
                .andRespond(
                        withSuccess(
                                "{\"option_id\":\"99\",\"model\":\"claude\"}",
                                MediaType.APPLICATION_JSON));
        assertThat(client.suggest(REQUEST)).isEqualTo(new Failed(Failure.INVALID_RESPONSE));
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
