package com.ssafy.kkugi.domain.member.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.member.application.LoginResult;
import com.ssafy.kkugi.domain.member.application.MemberAuthService;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberAuthenticationToken;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.TokenPair;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 플랜 T12~T14, T26~T27. 컨트롤러 슬라이스. 보안 필터는 끄고(인가는 AuthFilterTest) 응답 포장과 오류 코드만 본다.
// @AuthenticationPrincipal 인자 해석기는 @EnableWebSecurity가 등록하므로 그 설정만 슬라이스에 넣는다.
@WebMvcTest(AuthController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(AuthControllerTest.PrincipalResolverConfig.class)
class AuthControllerTest {

    // @Configuration이면 Boot가 이 클래스를 테스트 설정으로 삼아 컨트롤러 스캔을 건너뛴다. @TestConfiguration은 보태기만 한다
    @TestConfiguration
    @EnableWebSecurity
    static class PrincipalResolverConfig {}

    private static final TokenPair TOKENS =
            new TokenPair("access-token", "refresh-token", MemberRole.USER);

    @Autowired private MockMvc mockMvc;
    @MockitoBean private MemberAuthService memberAuthService;

    @Test
    void kakaoLoginReturnsTokensAndOnboardedFlag() throws Exception {
        given(memberAuthService.loginWithSocial("kakao", "provider-token"))
                .willReturn(new LoginResult(1L, false, TOKENS));

        mockMvc.perform(
                        post("/api/v1/auth/login/kakao")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"providerToken\":\"provider-token\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.accessToken").value("access-token"))
                .andExpect(jsonPath("$.data.refreshToken").value("refresh-token"))
                .andExpect(jsonPath("$.data.onboarded").value(false))
                .andExpect(jsonPath("$.data.memberId").value(1))
                .andExpect(jsonPath("$.data.role").value("USER"));
    }

    @Test
    void loginResponseContractRequiresMemberId() throws Exception {
        // 슬라이스에는 springdoc이 없으므로 재생성한 계약 파일을 읽는다
        JsonNode login =
                JsonMapper.builder()
                        .build()
                        .readTree(Files.readString(Path.of("../contracts/openapi.json")))
                        .at("/components/schemas/LoginResponse");

        assertThat(login.path("required").toString()).contains("\"memberId\"");
        assertThat(login.at("/properties/memberId/format").asText()).isEqualTo("int64");
    }

    @Test
    void kakaoLoginWithInvalidTokenReturns401() throws Exception {
        given(memberAuthService.loginWithSocial(eq("kakao"), any()))
                .willThrow(new BusinessException(ErrorCode.AUTH_SOCIAL_TOKEN_INVALID));

        mockMvc.perform(
                        post("/api/v1/auth/login/kakao")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"providerToken\":\"bad\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("AUTH_SOCIAL_TOKEN_INVALID"));
    }

    @Test
    void loginWithBlankProviderTokenReturns400() throws Exception {
        mockMvc.perform(
                        post("/api/v1/auth/login/kakao")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"providerToken\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    // 플랜 S15P31E101-266 T4. 재발급 응답도 토큰의 역할을 싣는다
    @Test
    void refreshReturnsNewPair() throws Exception {
        given(memberAuthService.refresh("old-refresh"))
                .willReturn(new TokenPair("access-token", "refresh-token", MemberRole.ADMIN));

        mockMvc.perform(
                        post("/api/v1/auth/refresh")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"refreshToken\":\"old-refresh\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").value("access-token"))
                .andExpect(jsonPath("$.data.refreshToken").value("refresh-token"))
                .andExpect(jsonPath("$.data.role").value("ADMIN"));
    }

    @Test
    void refreshWithInvalidTokenReturns401() throws Exception {
        given(memberAuthService.refresh("rotated"))
                .willThrow(new BusinessException(ErrorCode.AUTH_REFRESH_INVALID));

        mockMvc.perform(
                        post("/api/v1/auth/refresh")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"refreshToken\":\"rotated\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("AUTH_REFRESH_INVALID"));
    }

    // S15P31E101-294 플랜 T8
    @Test
    void refreshForWithdrawnMemberReturns401MemberWithdrawn() throws Exception {
        given(memberAuthService.refresh("withdrawn"))
                .willThrow(new BusinessException(ErrorCode.MEMBER_WITHDRAWN));

        mockMvc.perform(
                        post("/api/v1/auth/refresh")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"refreshToken\":\"withdrawn\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("MEMBER_WITHDRAWN"));
    }

    @Test
    void logoutReturns200WithNullData() throws Exception {
        // 보안 필터를 껐으므로 인증 객체를 직접 둔다. MockMvc는 같은 스레드에서 돌아 @AuthenticationPrincipal이 이 값을 읽는다
        AuthenticatedMember member = new AuthenticatedMember(7L, MemberRole.USER);
        Jwt jwt = Jwt.withTokenValue("token").header("alg", "HS256").subject("7").build();
        SecurityContextHolder.getContext()
                .setAuthentication(new MemberAuthenticationToken(member, jwt));
        try {
            mockMvc.perform(post("/api/v1/auth/logout"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data").doesNotExist());
        } finally {
            SecurityContextHolder.clearContext();
        }

        then(memberAuthService).should().logout(7L);
    }
}
