package com.ssafy.kkugi.domain.member.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.member.application.LoginResult;
import com.ssafy.kkugi.domain.member.application.MemberAuthService;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.TokenPair;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

// 플랜 T20~T21. 개발용 로그인은 설정이 켜진 환경에만 존재하고, 꺼진 환경에서는 404다(docs/design/auth.md 5.5절).
class DevLoginControllerTest {

    private static final String PATH = "/api/v1/auth/login/dev";

    @Nested
    @WebMvcTest({AuthController.class, DevLoginController.class, DevLoginDisabledController.class})
    @AutoConfigureMockMvc(addFilters = false)
    class Disabled {

        @Autowired private ApplicationContext context;
        @Autowired private MockMvc mockMvc;
        @MockitoBean private MemberAuthService memberAuthService;

        @Test
        void controllerIsAbsentByDefault() {
            assertThat(context.getBeansOfType(DevLoginController.class)).isEmpty();
            assertThat(context.getBeansOfType(DevLoginDisabledController.class)).hasSize(1);
        }

        @Test
        void disabledByDefaultReturns404EvenWithEmailBody() throws Exception {
            // 소셜 로그인 매핑(/login/{provider})의 본문 검증 400보다 먼저 404가 나야 한다
            mockMvc.perform(
                            post(PATH)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"email\":\"dev@kkugi.test\"}"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
            then(memberAuthService).shouldHaveNoInteractions();
        }
    }

    @Nested
    @WebMvcTest({DevLoginController.class, DevLoginDisabledController.class})
    @AutoConfigureMockMvc(addFilters = false)
    @TestPropertySource(properties = "kkugi.auth.dev-login-enabled=true")
    class Enabled {

        @Autowired private ApplicationContext context;
        @Autowired private MockMvc mockMvc;
        @MockitoBean private MemberAuthService memberAuthService;

        @Test
        void onlyEnabledControllerIsPresent() {
            assertThat(context.getBeansOfType(DevLoginController.class)).hasSize(1);
            assertThat(context.getBeansOfType(DevLoginDisabledController.class)).isEmpty();
        }

        // 플랜 S15P31E101-266 T3. 로그인 응답이 토큰의 역할을 싣는다
        @Test
        void enabledIssuesTokens() throws Exception {
            given(memberAuthService.loginWithDevEmail("dev@kkugi.test"))
                    .willReturn(
                            new LoginResult(3L, false, new TokenPair("a", "r", MemberRole.ADMIN)));

            mockMvc.perform(
                            post(PATH)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"email\":\"dev@kkugi.test\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.accessToken").value("a"))
                    .andExpect(jsonPath("$.data.refreshToken").value("r"))
                    .andExpect(jsonPath("$.data.onboarded").value(false))
                    .andExpect(jsonPath("$.data.memberId").value(3))
                    .andExpect(jsonPath("$.data.role").value("ADMIN"));
        }

        @Test
        void invalidEmailReturns400() throws Exception {
            mockMvc.perform(
                            post(PATH)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"email\":\"not-an-email\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        }
    }
}
