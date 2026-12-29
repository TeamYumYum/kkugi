package com.ssafy.kkugi.global.security;

import com.ssafy.kkugi.global.properties.PhotoStorageProperties;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * 보안 필터 체인(ADR-0019, docs/design/auth.md).
 *
 * <p>세션 없는 REST API다. 공개 경로를 뺀 모든 요청은 {@code Authorization: Bearer} 액세스 토큰이 있어야 한다. 검증은 Spring
 * Security 리소스 서버가 {@link JwtDecoder}로 하고, 토큰이 없거나 틀리면 401, 역할이 모자라면 403을 {@code ApiResponse} 모양으로
 * 쓴다. 관리자 API는 {@link #ADMIN_PATHS} 경로 규칙과 컨트롤러의 {@code @PreAuthorize("hasRole('ADMIN')")}로 두 번 건다.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    /**
     * 인증 없이 열어 두는 경로. actuator는 관리 포트(8081)에만 있고 nginx가 프록시하지 않아 compose 내부망에서만 닿는다. 노출 범위는 {@code
     * observability.yml}의 endpoint 설정이 정한다.
     */
    static final String[] PUBLIC_PATHS = {
        "/actuator/**", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html"
    };

    /** 토큰을 얻는 경로. POST만 연다(docs/design/auth.md 4장). */
    static final String[] PUBLIC_AUTH_PATHS = {"/api/v1/auth/login/**", "/api/v1/auth/refresh"};

    /** 결제사가 부르는 웹훅. 로그인 대신 요청 서명으로 출처를 확인한다(ADR-0038). */
    static final String PAYMENT_WEBHOOK_PATH = "/api/v1/payments/webhooks/toss";

    /**
     * ADMIN만 부르는 경로. 메서드 보안은 요청 본문과 쿼리를 읽은 뒤에 돌아서, USER가 형식이 틀린 요청을 보내면 403 대신 400을 받는다. 그래서 보안
     * 필터에서 먼저 역할을 확인한다(S15P31E101-204).
     */
    static final String[] ADMIN_PATHS = {"/api/v1/admin/**"};

    private final JwtDecoder jwtDecoder;
    private final MemberJwtAuthenticationConverter jwtAuthenticationConverter;
    private final ApiResponseSecurityErrorHandler securityErrorHandler;

    /**
     * @param photoStorage 사진 저장소 구현. 로컬 파일 저장소일 때만 그 사진 경로를 인증 없이 연다(S15P31E101-387). 배포의 S3 저장소는
     *     presigned URL로 S3에서 직접 받으므로 서버 경로를 열지 않는다
     */
    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            @Value("${kkugi.storage.photo.type:S3}") PhotoStorageProperties.Type photoStorage)
            throws Exception {
        boolean localPhotos = photoStorage == PhotoStorageProperties.Type.LOCAL;
        http.csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(
                        session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(
                        auth ->
                                (localPhotos
                                                ? auth.requestMatchers(
                                                                HttpMethod.GET,
                                                                PhotoStorageProperties.Local
                                                                                .URL_PATH
                                                                        + "**")
                                                        .permitAll()
                                                : auth)
                                        .requestMatchers(PUBLIC_PATHS)
                                        .permitAll()
                                        .requestMatchers(HttpMethod.POST, PUBLIC_AUTH_PATHS)
                                        .permitAll()
                                        .requestMatchers(HttpMethod.POST, PAYMENT_WEBHOOK_PATH)
                                        .permitAll()
                                        .requestMatchers(ADMIN_PATHS)
                                        .hasRole(MemberRole.ADMIN.name())
                                        .anyRequest()
                                        .authenticated())
                .oauth2ResourceServer(
                        oauth2 ->
                                oauth2.bearerTokenResolver(publicAuthPathAwareResolver())
                                        .jwt(
                                                jwt ->
                                                        jwt.decoder(jwtDecoder)
                                                                .jwtAuthenticationConverter(
                                                                        jwtAuthenticationConverter))
                                        .authenticationEntryPoint(securityErrorHandler)
                                        .accessDeniedHandler(securityErrorHandler))
                .exceptionHandling(
                        handling ->
                                handling.authenticationEntryPoint(securityErrorHandler)
                                        .accessDeniedHandler(securityErrorHandler));
        return http.build();
    }

    /**
     * 토큰을 얻는 공개 경로에서는 {@code Authorization} 헤더를 보지 않는다. 폰이 모든 요청에 헤더를 붙이면 만료된 액세스 토큰이 재발급 요청에도
     * 실리는데, 리소스 서버는 permitAll보다 먼저 토큰을 검증해 401을 내기 때문이다(docs/design/auth.md 5.3절).
     */
    static BearerTokenResolver publicAuthPathAwareResolver() {
        PathPatternRequestMatcher.Builder matchers = PathPatternRequestMatcher.withDefaults();
        RequestMatcher publicAuth =
                new OrRequestMatcher(
                        java.util.Arrays.stream(PUBLIC_AUTH_PATHS)
                                .map(
                                        pattern ->
                                                (RequestMatcher)
                                                        matchers.matcher(HttpMethod.POST, pattern))
                                .toList());
        DefaultBearerTokenResolver delegate = new DefaultBearerTokenResolver();
        return (HttpServletRequest request) ->
                publicAuth.matches(request) ? null : delegate.resolve(request);
    }
}
