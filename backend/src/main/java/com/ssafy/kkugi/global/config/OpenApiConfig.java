package com.ssafy.kkugi.global.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * springdoc 문서 정보(ADR-09). {@code /v3/api-docs}가 {@code contracts/openapi.json}의 원천이다.
 *
 * <p>생성 경로와 CI 재생성은 저장소 루트 {@code contracts/README.md}를 본다.
 *
 * <p>Swagger UI의 Authorize에 액세스 토큰을 넣을 수 있게 Bearer 인증 방식을 문서 전체에 건다. 토큰을 얻는 공개 경로에도 표시되지만, 그 경로는
 * {@code Authorization} 헤더를 보지 않는다({@code SecurityConfig}). 서버 주소는 같은 출처({@code /})로 둔다. 요청에서 만들면
 * TLS를 끝내는 nginx 뒤라 {@code http://}가 되어 HTTPS 페이지의 Swagger UI가 호출하지 못한다.
 */
@Configuration
public class OpenApiConfig {

    static final String BEARER_AUTH = "bearerAuth";

    @Bean
    public OpenAPI nyamnyamOpenApi() {
        return new OpenAPI()
                .info(new Info().title("NyamNyam Coach API").version("v1").description("냠냠코치 API"))
                .servers(List.of(new Server().url("/")))
                .components(
                        new Components()
                                .addSecuritySchemes(
                                        BEARER_AUTH,
                                        new SecurityScheme()
                                                .type(SecurityScheme.Type.HTTP)
                                                .scheme("bearer")
                                                .bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH));
    }
}
