package com.ssafy.kkugi.contract;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

// API 계약 생성(contracts/README.md). scripts/contracts/generate_openapi.py가 환경 변수를 켜고 이 테스트만 실행한다.
// 환경 변수가 없으면 건너뛰므로 평소 빌드는 계약 파일을 바꾸지 않는다.
// 개발용 로그인을 켠 문맥에서 만든다. 꺼진 환경에서는 이 경로가 없지만 웹이 그 요청을 생성 타입으로 쓰기 때문이다(S15P31E101-266).
// 들여써서 저장한다. 한 줄이면 계약을 바꾸는 MR끼리 서로 다른 API를 고쳐도 항상 충돌한다(S15P31E101-292).
@SpringBootTest(
        properties = {
            "kkugi.auth.dev-login-enabled=true",
            "springdoc.writer-with-default-pretty-printer=true"
        })
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "KKUGI_EXPORT_OPENAPI", matches = "true")
class OpenApiContractExportTest {

    static final Path CONTRACT = Path.of("../contracts/openapi.json");

    @Autowired private MockMvc mockMvc;

    @Test
    void 계약_파일을_쓴다() throws Exception {
        byte[] body =
                mockMvc.perform(get("/v3/api-docs"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray();
        Files.write(CONTRACT, body);
    }
}
