package com.ssafy.kkugi.global.config;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

// 플랜 S15P31E101-178 T1~T4. 서버의 Swagger UI에서 토큰을 넣어 보호된 API를 호출할 수 있게 하는 문서 설정.
@SpringBootTest
@AutoConfigureMockMvc
class OpenApiConfigTest {

    @Autowired private MockMvc mockMvc;

    @Test
    void bearerAuthSchemeIsRegistered() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.type").value("http"))
                .andExpect(
                        jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
                .andExpect(
                        jsonPath("$.components.securitySchemes.bearerAuth.bearerFormat")
                                .value("JWT"));
    }

    @Test
    void bearerAuthIsDefaultSecurity() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.security[0].bearerAuth").isArray());
    }

    @Test
    void serverUrlIsSameOrigin() throws Exception {
        // TLS를 nginx가 끝내므로 요청에서 만든 주소는 http://가 되어 HTTPS 페이지에서 막힌다. 같은 출처로 고정한다
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.servers", hasSize(1)))
                .andExpect(jsonPath("$.servers[0].url").value("/"));
    }

    @Test
    void swaggerUiIsPublic() throws Exception {
        mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
    }
}
