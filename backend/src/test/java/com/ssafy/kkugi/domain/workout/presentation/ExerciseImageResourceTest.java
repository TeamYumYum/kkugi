package com.ssafy.kkugi.domain.workout.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// GET /api/v1/exercise-images/{파일 이름}: classpath exercise-images/의 PNG를 다른 API와 같은 인증으로
// 내준다(S15P31E101-264).
@SpringBootTest
@AutoConfigureMockMvc
class ExerciseImageResourceTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenService jwtTokenService;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;

    @BeforeEach
    void onboardedMember() {
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(true);
    }

    @Test
    void 그림을_PNG로_길게_캐시하도록_내준다() throws Exception {
        byte[] body =
                mockMvc.perform(authorized(get("/api/v1/exercise-images/0042-relaxation.png")))
                        .andExpect(status().isOk())
                        .andExpect(content().contentType(MediaType.IMAGE_PNG))
                        .andExpect(
                                header().string(
                                                HttpHeaders.CACHE_CONTROL,
                                                "max-age=2592000, private"))
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray();
        // PNG 시그니처
        assertThat(body).startsWith(0x89, 'P', 'N', 'G');
    }

    @Test
    void 없는_그림은_404다() throws Exception {
        mockMvc.perform(authorized(get("/api/v1/exercise-images/9999-relaxation.png")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
    }

    // 온보딩 검사가 리소스 핸들러에도 걸린다(플랜 결정 5). 게이트 등록 방식이 바뀌어 그림 경로만 열리면 여기서 드러난다
    @Test
    void 온보딩_전_회원은_403이다() throws Exception {
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(false);
        mockMvc.perform(authorized(get("/api/v1/exercise-images/0042-relaxation.png")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("MEMBER_NOT_ONBOARDED"));
    }

    @Test
    void 토큰이_없으면_401이다() throws Exception {
        mockMvc.perform(get("/api/v1/exercise-images/0042-relaxation.png"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    @Test
    void 그림_폴더_밖의_파일은_내주지_않는다() throws Exception {
        for (String path :
                new String[] {
                    "/api/v1/exercise-images/../application.yml",
                    "/api/v1/exercise-images/..%2Fapplication.yml",
                    "/api/v1/exercise-images/%2e%2e/application.yml"
                }) {
            MockHttpServletResponse response =
                    mockMvc.perform(authorized(get(path))).andReturn().getResponse();
            assertThat(response.getStatus()).as(path).isNotEqualTo(200);
            assertThat(response.getContentAsString(StandardCharsets.UTF_8))
                    .as(path)
                    .doesNotContain("spring:");
        }
    }

    private MockHttpServletRequestBuilder authorized(MockHttpServletRequestBuilder request) {
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(1L, MemberRole.USER), UUID.randomUUID().toString());
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }
}
