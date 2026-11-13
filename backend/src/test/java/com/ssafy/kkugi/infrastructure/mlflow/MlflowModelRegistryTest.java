package com.ssafy.kkugi.infrastructure.mlflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.ssafy.kkugi.domain.admin.application.ModelRegistry;
import com.ssafy.kkugi.domain.admin.application.ModelRegistry.ModelVersion;
import com.ssafy.kkugi.domain.admin.application.ModelRegistry.Tag;
import com.ssafy.kkugi.domain.admin.model.ModelStage;
import com.ssafy.kkugi.domain.admin.model.ModelVersionStatus;
import com.ssafy.kkugi.global.properties.MlflowProperties;
import java.net.ServerSocket;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

// 플랜 S15P31E101-655 T1~T4. MLflow 모델 레지스트리 REST 2.0 호출과 실패 변환.
class MlflowModelRegistryTest {

    private static final String BASE_URL = "http://mlflow.test:5000";
    private static final String SEARCH_BODY =
            """
            {"model_versions":[
              {"name":"nyamnyam-vision","version":"1","creation_timestamp":1762000000000,
               "last_updated_timestamp":1762900000000,"current_stage":"Archived","description":"",
               "source":"models:/x","run_id":"r1","status":"READY","tags":[]},
              {"name":"nyamnyam-vision","version":"2","creation_timestamp":1762500000000,
               "last_updated_timestamp":1762900000000,"current_stage":"Production","description":"G3 후보",
               "run_id":"51f35a90","status":"READY",
               "tags":[{"key":"gate_reason","value":"기존396 Top1 380/396"},{"key":"approved_by","value":"member:9"}]},
              {"name":"nyamnyam-vision","version":"3","creation_timestamp":1762800000000,
               "current_stage":"None","status":"PENDING_REGISTRATION"}
            ],"next_page_token":""}
            """;

    private MockRestServiceServer server;
    private MlflowModelRegistry registry;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        registry = new MlflowModelRegistry(builder, properties(BASE_URL));
    }

    // T1
    @Test
    void lists_versions_of_configured_model() {
        server.expect(
                        requestTo(
                                org.hamcrest.Matchers.startsWith(
                                        BASE_URL + MlflowModelRegistry.SEARCH_PATH + "?")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(queryParam("filter", "name%3D%27nyamnyam-vision%27"))
                .andRespond(withSuccess(SEARCH_BODY, MediaType.APPLICATION_JSON));

        List<ModelVersion> versions = registry.listVersions();

        server.verify();
        assertThat(versions).hasSize(3);
        ModelVersion v2 = versions.get(1);
        assertThat(v2.version()).isEqualTo("2");
        assertThat(v2.stage()).isEqualTo(ModelStage.PRODUCTION);
        assertThat(v2.isReady()).isTrue();
        assertThat(versions.get(2).status()).isEqualTo(ModelVersionStatus.PENDING_REGISTRATION);
        assertThat(v2.createdAt()).isEqualTo(Instant.ofEpochMilli(1762500000000L));
        assertThat(v2.runId()).isEqualTo("51f35a90");
        assertThat(v2.description()).isEqualTo("G3 후보");
        // 태그는 키 순서다
        assertThat(v2.tags())
                .containsExactly(
                        new Tag("approved_by", "member:9"),
                        new Tag("gate_reason", "기존396 Top1 380/396"));
        assertThat(versions.get(0).stage()).isEqualTo(ModelStage.ARCHIVED);
        assertThat(versions.get(0).description()).isNull();
        assertThat(versions.get(2).stage()).isEqualTo(ModelStage.NONE);
        assertThat(versions.get(2).isReady()).isFalse();
        assertThat(versions.get(2).lastUpdatedAt()).isNull();
    }

    @Test
    void empty_registry_lists_nothing() {
        server.expect(method(HttpMethod.GET))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertThat(registry.listVersions()).isEmpty();
    }

    // T2
    @Test
    void promote_archives_existing_versions() {
        server.expect(requestTo(BASE_URL + MlflowModelRegistry.TRANSITION_PATH))
                .andExpect(method(HttpMethod.POST))
                .andExpect(
                        content()
                                .json(
                                        """
                                        {"name":"nyamnyam-vision","version":"2","stage":"Production",
                                         "archive_existing_versions":true}
                                        """,
                                        org.springframework.test.json.JsonCompareMode.STRICT))
                .andRespond(withSuccess("{\"model_version\":{}}", MediaType.APPLICATION_JSON));

        registry.promoteToProduction("2");

        server.verify();
    }

    // T3
    @Test
    void set_tag_sends_name_version_key_value() {
        server.expect(requestTo(BASE_URL + MlflowModelRegistry.SET_TAG_PATH))
                .andExpect(method(HttpMethod.POST))
                .andExpect(
                        content()
                                .json(
                                        """
                                        {"name":"nyamnyam-vision","version":"2","key":"approved_by","value":"member:9"}
                                        """,
                                        org.springframework.test.json.JsonCompareMode.STRICT))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        registry.setTag("2", "approved_by", "member:9");

        server.verify();
    }

    // T4
    @Test
    void registry_error_is_unavailable_without_body() {
        server.expect(method(HttpMethod.GET))
                .andRespond(
                        withServerError()
                                .body(
                                        "{\"error_code\":\"INTERNAL_ERROR\",\"message\":\"sqlite path /mlflow/mlflow.db\"}")
                                .contentType(MediaType.APPLICATION_JSON));

        assertThatThrownBy(registry::listVersions)
                .isInstanceOf(ModelRegistry.UnavailableException.class)
                .hasMessageNotContaining("sqlite")
                .hasMessageNotContaining("mlflow.test");
    }

    // T4
    @Test
    void unknown_stage_is_unavailable() {
        server.expect(method(HttpMethod.GET))
                .andRespond(
                        withSuccess(
                                """
                                {"model_versions":[{"name":"nyamnyam-vision","version":"1","current_stage":"Canary","status":"READY"}]}
                                """,
                                MediaType.APPLICATION_JSON));

        assertThatThrownBy(registry::listVersions)
                .isInstanceOf(ModelRegistry.UnavailableException.class);
    }

    // T4
    @Test
    void connection_refused_is_unavailable() throws Exception {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        MlflowModelRegistry real = new MlflowModelRegistry(properties("http://127.0.0.1:" + port));

        assertThatThrownBy(() -> real.promoteToProduction("2"))
                .isInstanceOf(ModelRegistry.UnavailableException.class)
                .hasMessageNotContaining("127.0.0.1");
    }

    @Test
    void blank_model_name_falls_back_to_default() {
        MlflowProperties properties =
                new MlflowProperties(BASE_URL, " ", Duration.ofSeconds(1), Duration.ofSeconds(1));

        assertThat(properties.modelName()).isEqualTo("nyamnyam-vision");
    }

    private static MlflowProperties properties(String baseUrl) {
        return new MlflowProperties(
                baseUrl, "nyamnyam-vision", Duration.ofSeconds(1), Duration.ofSeconds(2));
    }
}
