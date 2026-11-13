package com.ssafy.kkugi.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.ssafy.kkugi.domain.admin.application.ServingModelProbe;
import com.ssafy.kkugi.domain.admin.application.ServingModelProbe.ServingModel;
import com.ssafy.kkugi.global.properties.AiProperties;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

// 플랜 S15P31E101-655 T12. 인식 서버가 지금 쓰는 모델을 /ai/health에서 읽는다.
class FastApiServingModelProbeTest {

    private static final String BASE_URL = "http://ai.test:8000";

    private MockRestServiceServer server;
    private FastApiServingModelProbe probe;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        probe =
                new FastApiServingModelProbe(
                        builder,
                        new AiProperties(BASE_URL, Duration.ofSeconds(1), Duration.ofSeconds(1)));
    }

    // T12
    @Test
    void reads_vision_model_from_health() {
        server.expect(requestTo(BASE_URL + "/ai/health"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(
                        withSuccess(
                                """
                                {"status":"ok","service":"ai","claude_mode":"mock",
                                 "vision_model":{"loaded":true,"ready":true,"name":"nyamnyam-vision",
                                                 "version":"2","stage":"Production","source":"cache"}}
                                """,
                                MediaType.APPLICATION_JSON));

        Optional<ServingModel> serving = probe.current();

        assertThat(serving)
                .contains(
                        new ServingModel(
                                "nyamnyam-vision",
                                "2",
                                "Production",
                                true,
                                ServingModelProbe.Source.CACHE));
    }

    // T12
    @Test
    void model_not_loaded_has_null_version() {
        server.expect(method(HttpMethod.GET))
                .andRespond(
                        withSuccess(
                                """
                                {"status":"ok","service":"ai","claude_mode":"mock",
                                 "vision_model":{"loaded":false,"ready":false}}
                                """,
                                MediaType.APPLICATION_JSON));

        assertThat(probe.current()).contains(new ServingModel(null, null, null, false, null));
    }

    // T12
    @Test
    void failure_is_empty() {
        server.expect(method(HttpMethod.GET)).andRespond(withServerError());

        assertThat(probe.current()).isEmpty();
    }
}
