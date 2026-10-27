package com.ssafy.kkugi.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.util.List;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 플랜 S15P31E101-266 T5. 저장된 계약이 생성 스크립트의 설정(개발용 로그인 켜짐)으로 만들어졌는지와 로그인 응답의 역할을 본다.
class OpenApiContractTest {

    @Test
    void 저장된_계약에_개발용_로그인과_역할이_있다() throws Exception {
        JsonNode root =
                JsonMapper.builder()
                        .build()
                        .readTree(Files.readString(OpenApiContractExportTest.CONTRACT));
        JsonNode schemas = root.path("components").path("schemas");

        assertThat(root.path("paths").path("/api/v1/auth/login/dev").has("post")).isTrue();
        assertThat(strings(schemas.path("DevLoginRequest").path("required")))
                .containsExactly("email");
        for (String name : List.of("LoginResponse", "TokenResponse")) {
            JsonNode schema = schemas.path(name);
            assertThat(strings(schema.path("properties").path("role").path("enum")))
                    .containsExactly("USER", "ADMIN");
            assertThat(strings(schema.path("required"))).doesNotContain("role");
        }
    }

    private static List<String> strings(JsonNode node) {
        return StreamSupport.stream(node.spliterator(), false).map(JsonNode::asText).toList();
    }
}
