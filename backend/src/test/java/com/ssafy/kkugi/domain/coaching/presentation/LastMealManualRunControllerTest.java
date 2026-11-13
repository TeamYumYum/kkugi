package com.ssafy.kkugi.domain.coaching.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.coaching.application.LastMealManualRunService;
import com.ssafy.kkugi.domain.coaching.model.LastMealRecommendationStatus;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

// 플랜 S15P31E101-671 T2·T3. 설정을 켠 서버에서 관리자 인가, 요청 검사, 응답 모양을 본다. 생성 규칙은 서비스 테스트가 본다.
@SpringBootTest(properties = "kkugi.coaching.last-meal.manual-run-enabled=true")
@AutoConfigureMockMvc
class LastMealManualRunControllerTest {

    static final String PATH = "/api/v1/admin/last-meal-recommendations/run";
    private static final long ADMIN = 1L;
    private static final long USER = 2L;
    private static final long MEMBER = 96_101L;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired private MockMvc mockMvc;
    @Autowired private LastMealManualRunController controller;
    @Autowired private JwtTokenService jwtTokenService;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;
    @MockitoBean private LastMealManualRunService service;

    @BeforeEach
    void onboarded() {
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(true);
    }

    // T2
    @Test
    void ADMIN만_부른다() throws Exception {
        given(service.run(MEMBER))
                .willReturn(
                        new LastMealManualRunService.Result(
                                MEMBER,
                                LocalDate.of(2026, 11, 13),
                                LastMealRecommendationStatus.RECOMMENDED,
                                true));
        String body = body(MEMBER);

        mockMvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(
                        as(post(PATH), USER, MemberRole.USER)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        verify(service, never()).run(anyLong());

        String response =
                mockMvc.perform(
                                as(post(PATH), ADMIN, MemberRole.ADMIN)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(body))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.memberId").value(MEMBER))
                        .andExpect(jsonPath("$.data.date").value("2026-11-13"))
                        .andExpect(jsonPath("$.data.status").value("RECOMMENDED"))
                        .andExpect(jsonPath("$.data.notified").value(true))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        // D6: 음식 이름은 싣지 않는다
        List<String> keys = new ArrayList<>();
        JSON.readTree(response).get("data").properties().forEach(e -> keys.add(e.getKey()));
        assertThat(keys).containsExactlyInAnyOrder("memberId", "date", "status", "notified");
    }

    // T3
    @Test
    void 본문_검사() throws Exception {
        for (String body : List.of("{}", "{\"memberId\":0}", "{\"memberId\":-1}")) {
            mockMvc.perform(
                            as(post(PATH), ADMIN, MemberRole.ADMIN)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        }
        verify(service, never()).run(anyLong());
    }

    // T2 보조: 경로 규칙과 별도로 컨트롤러의 @PreAuthorize도 USER를 막는다(520 리뷰 X6과 같은 확인)
    @Test
    void 컨트롤러도_ADMIN을_검사한다() {
        SecurityContextHolder.getContext()
                .setAuthentication(
                        UsernamePasswordAuthenticationToken.authenticated(
                                "2", null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        try {
            assertThatThrownBy(() -> controller.run(new LastMealManualRunRequest(MEMBER)))
                    .isInstanceOf(AccessDeniedException.class);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    static String body(long memberId) {
        return "{\"memberId\":" + memberId + "}";
    }

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder request, long memberId, MemberRole role) {
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(memberId, role), UUID.randomUUID().toString());
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }
}
