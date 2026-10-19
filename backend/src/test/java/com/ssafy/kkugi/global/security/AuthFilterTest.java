package com.ssafy.kkugi.global.security;

import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.global.response.ApiResponse;
import com.ssafy.kkugi.global.security.jwt.JwtClaims;
import com.ssafy.kkugi.global.security.jwt.JwtConfig;
import com.ssafy.kkugi.global.security.jwt.JwtTestSupport;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

// 플랜 T4~T8. 보안 필터 체인을 실제로 태워 401·403 모양, principal 전달, 공개 경로를 본다. 테스트 전용 컨트롤러를 보호 경로와
// 공개 인증 경로 자리에 둔다(슬라이스에는 AuthController가 없다).
@WebMvcTest(controllers = AuthFilterTest.ProbeController.class)
@Import({
    SecurityConfig.class,
    JwtConfig.class,
    JwtTokenService.class,
    MemberJwtAuthenticationConverter.class,
    ApiResponseSecurityErrorHandler.class,
    AuthFilterTest.ProbeController.class
})
class AuthFilterTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenService jwtTokenService;
    @Autowired private JwtEncoder jwtEncoder;

    @Test
    void protectedPathWithoutTokenReturns401() throws Exception {
        mockMvc.perform(get("/probe/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    @Test
    void protectedPathWithExpiredTokenReturns401() throws Exception {
        mockMvc.perform(
                        get("/probe/me")
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + expiredAccessToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    @Test
    void refreshTokenIsNotAcceptedOnProtectedPath() throws Exception {
        String refresh =
                jwtTokenService.createRefreshToken(
                        JwtTestSupport.member(7L, MemberRole.USER), "refresh-jti");

        mockMvc.perform(get("/probe/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + refresh))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    @Test
    void signedTokenWithMalformedClaimsReturns401NotServerError() throws Exception {
        // 서명은 맞지만 sub가 숫자가 아니고 role이 없다. 컨버터 실패가 500이 아니라 401이어야 한다
        Instant now = Instant.now();
        JwtClaimsSet claims =
                JwtClaimsSet.builder()
                        .subject("not-a-number")
                        .id("odd")
                        .issuedAt(now)
                        .expiresAt(now.plus(Duration.ofMinutes(5)))
                        .claim(JwtClaims.TYPE, JwtClaims.TYPE_ACCESS)
                        .build();
        String odd =
                jwtEncoder
                        .encode(
                                JwtEncoderParameters.from(
                                        JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                        .getTokenValue();

        mockMvc.perform(get("/probe/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + odd))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    @Test
    void validTokenDeliversAuthenticatedMember() throws Exception {
        String token =
                jwtTokenService.createAccessToken(
                        JwtTestSupport.member(7L, MemberRole.USER), "jti-ok");

        mockMvc.perform(get("/probe/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").value("7:USER"));
    }

    @Test
    void publicPathsWithoutTokenAreNot401() throws Exception {
        // 슬라이스에는 actuator·springdoc이 없어 404가 나지만, 보안 필터가 401로 막지 않는 것이 확인 대상이다
        mockMvc.perform(get("/actuator/health")).andExpect(status().is(not(401)));
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().is(not(401)));
    }

    @Test
    void publicAuthPathsAcceptPostWithoutToken() throws Exception {
        mockMvc.perform(post("/api/v1/auth/refresh"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value("refresh"));
        mockMvc.perform(post("/api/v1/auth/login/kakao"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value("login"));
    }

    @Test
    void publicAuthPathsIgnoreExpiredBearerToken() throws Exception {
        // 폰이 모든 요청에 헤더를 붙여도 만료 토큰이 재발급을 막지 않는다(docs/design/auth.md 5.3절)
        mockMvc.perform(
                        post("/api/v1/auth/refresh")
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + expiredAccessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value("refresh"));
    }

    @Test
    void publicAuthPathsAreOnlyOpenForPost() throws Exception {
        mockMvc.perform(get("/api/v1/auth/refresh"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    @Test
    void userRoleOnAdminEndpointReturns403() throws Exception {
        String token =
                jwtTokenService.createAccessToken(
                        JwtTestSupport.member(7L, MemberRole.USER), "jti-user");

        mockMvc.perform(get("/probe/admin").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    void adminRoleOnAdminEndpointReturns200() throws Exception {
        String token =
                jwtTokenService.createAccessToken(
                        JwtTestSupport.member(9L, MemberRole.ADMIN), "jti-admin");

        mockMvc.perform(get("/probe/admin").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value("admin:9"));
    }

    private static String expiredAccessToken() {
        Clock past = Clock.fixed(Instant.now().minus(Duration.ofMinutes(35)), ZoneOffset.UTC);
        return JwtTestSupport.tokenService(JwtTestSupport.SECRET, past)
                .createAccessToken(JwtTestSupport.member(7L, MemberRole.USER), "old");
    }

    @RestController
    static class ProbeController {

        @GetMapping("/probe/me")
        ResponseEntity<ApiResponse<String>> me(
                @AuthenticationPrincipal AuthenticatedMember member) {
            return ResponseEntity.ok(ApiResponse.ok(member.memberId() + ":" + member.role()));
        }

        @PreAuthorize("hasRole('ADMIN')")
        @GetMapping("/probe/admin")
        ResponseEntity<ApiResponse<String>> admin(
                @AuthenticationPrincipal AuthenticatedMember member) {
            return ResponseEntity.ok(ApiResponse.ok("admin:" + member.memberId()));
        }

        // 공개 인증 경로 자리. 실제 컨트롤러는 슬라이스 밖이라 필터 통과 여부만 본다
        @PostMapping("/api/v1/auth/refresh")
        ResponseEntity<ApiResponse<String>> refresh() {
            return ResponseEntity.ok(ApiResponse.ok("refresh"));
        }

        @PostMapping("/api/v1/auth/login/{provider}")
        ResponseEntity<ApiResponse<String>> login() {
            return ResponseEntity.ok(ApiResponse.ok("login"));
        }
    }
}
