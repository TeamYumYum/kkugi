package com.ssafy.kkugi.global.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.SpecVersion;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import java.util.Set;
import org.springdoc.core.customizers.OpenApiCustomizer;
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

    /**
     * {@code @Schema(nullable = true)}인 참조 필드를 "참조 객체 또는 null"로 내보낸다. springdoc은 이런 필드를 {@code
     * {"type":"null","$ref":...}}로 만드는데, OpenAPI 3.1에서는 {@code $ref} 옆의 type도 함께 적용되어 객체도 null도 받지
     * 못하는 계약이 된다(S15P31E101-116). nullable로 표시하지 않은 참조 필드는 바꾸지 않는다.
     */
    @Bean
    public OpenApiCustomizer nullableReferenceProperties() {
        return openApi -> {
            if (openApi.getComponents() == null || openApi.getComponents().getSchemas() == null) {
                return;
            }
            for (Schema<?> schema : openApi.getComponents().getSchemas().values()) {
                if (schema.getProperties() != null) {
                    schema.getProperties()
                            .replaceAll((name, property) -> nullableReference(property));
                }
            }
        };
    }

    private static Schema<?> nullableReference(Schema<?> property) {
        if (property.get$ref() == null || !isNullable(property)) {
            return property;
        }
        return new Schema<>()
                .specVersion(SpecVersion.V31)
                .anyOf(
                        List.of(
                                new Schema<>()
                                        .specVersion(SpecVersion.V31)
                                        .$ref(property.get$ref()),
                                new Schema<>().specVersion(SpecVersion.V31).types(Set.of("null"))))
                .description(property.getDescription());
    }

    /** v2 질문의 선언된 필드만 허용한다. 3.1의 propertyNames는 Kotlin 생성기가 DTO를 Map으로 해석하지 않는다. */
    @Bean
    public OpenApiCustomizer personalChatRequestProperties() {
        return openApi -> {
            var request = openApi.getComponents().getSchemas().get("PersonalChatRequest");
            if (request != null) {
                var names = new io.swagger.v3.oas.models.media.StringSchema();
                names.setEnum(List.of("question", "previousQuestion"));
                request.setPropertyNames(names);
            }
        };
    }

    private static boolean isNullable(Schema<?> property) {
        return "null".equals(property.getType())
                || (property.getTypes() != null && property.getTypes().contains("null"))
                || Boolean.TRUE.equals(property.getNullable());
    }
}
