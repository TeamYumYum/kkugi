package com.ssafy.kkugi.domain.coaching.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.coaching.application.CoachingMemberEraser;
import com.ssafy.kkugi.domain.coaching.application.WeeklyReportCommentWriter;
import com.ssafy.kkugi.domain.coaching.application.WeeklyReportNotifier;
import com.ssafy.kkugi.domain.coaching.model.ActivityLevel;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.Gender;
import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.coaching.model.TargetCalculator;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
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

// 플랜 S15P31E101-520 T1·T2·T9. 설정을 켠 서버에서 관리자 인가와 요청 검사를 본다.
@SpringBootTest(properties = "kkugi.coaching.weekly-report.manual-run-enabled=true")
@AutoConfigureMockMvc
class WeeklyReportManualRunControllerTest {

    static final String PATH = "/api/v1/admin/weekly-reports/run";
    private static final long ADMIN = 1L;
    private static final long USER = 2L;
    private static final long MEMBER = 95_301L;
    private static final LocalDate THIS_WEEK =
            LocalDate.now(ZoneId.of("Asia/Seoul"))
                    .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    private static final LocalDate LAST_WEEK = THIS_WEEK.minusWeeks(1);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired private MockMvc mockMvc;
    @Autowired private WeeklyReportManualRunController controller;
    @Autowired private JwtTokenService jwtTokenService;
    @Autowired private CoachingPlanRepository plans;
    @Autowired private CoachingMemberEraser eraser;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;
    @MockitoBean private WeeklyReportNotifier notifier;
    @MockitoBean private WeeklyReportCommentWriter commentWriter;

    @BeforeEach
    void onboarded() {
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(true);
    }

    @AfterEach
    void cleanUp() {
        eraser.erase(MEMBER);
    }

    // T1·T9
    @Test
    void ADMIN만_부른다() throws Exception {
        plans.saveAndFlush(
                CoachingPlan.byFormula(
                        MEMBER,
                        new PlanInput(
                                Gender.FEMALE,
                                LocalDate.of(1996, 3, 1),
                                new BigDecimal("160"),
                                new BigDecimal("60"),
                                HealthGoal.LOSE,
                                ActivityLevel.MODERATE),
                        new TargetCalculator(),
                        LAST_WEEK.minusWeeks(2)));
        String body = body(MEMBER, LAST_WEEK.toString());

        mockMvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(
                        as(post(PATH), USER, MemberRole.USER)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        String response =
                mockMvc.perform(
                                as(post(PATH), ADMIN, MemberRole.ADMIN)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(body))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.memberId").value(MEMBER))
                        .andExpect(jsonPath("$.data.weekStartDate").value(LAST_WEEK.toString()))
                        .andExpect(jsonPath("$.data.commentSource").value("FIXED"))
                        .andExpect(jsonPath("$.data.notified").value(true))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        // T9: 응답에 리포트 숫자·문장을 싣지 않는다
        List<String> keys = new ArrayList<>();
        JSON.readTree(response).get("data").properties().forEach(e -> keys.add(e.getKey()));
        assertThat(keys)
                .containsExactlyInAnyOrder(
                        "memberId", "weekStartDate", "commentSource", "notified");
    }

    // T2
    @Test
    void 날짜_검사() throws Exception {
        List<String> weeks =
                List.of(
                        LAST_WEEK.plusDays(1).toString(),
                        THIS_WEEK.toString(),
                        THIS_WEEK.plusWeeks(1).toString(),
                        "2026/10/26");
        for (String week : weeks) {
            mockMvc.perform(
                            as(post(PATH), ADMIN, MemberRole.ADMIN)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(body(MEMBER, week)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        }
    }

    // 리뷰 X6: 경로 규칙과 별도로 컨트롤러의 @PreAuthorize도 USER를 막는다
    @Test
    void 컨트롤러도_ADMIN을_검사한다() {
        SecurityContextHolder.getContext()
                .setAuthentication(
                        UsernamePasswordAuthenticationToken.authenticated(
                                "2", null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        try {
            assertThatThrownBy(
                            () ->
                                    controller.run(
                                            new WeeklyReportManualRunRequest(MEMBER, LAST_WEEK)))
                    .isInstanceOf(AccessDeniedException.class);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    // T4 보조: 대상이 아닌 회원(계획 없음)은 400
    @Test
    void 대상이_아니면_400() throws Exception {
        mockMvc.perform(
                        as(post(PATH), ADMIN, MemberRole.ADMIN)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body(MEMBER, LAST_WEEK.toString())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    static String body(long memberId, String week) {
        return "{\"memberId\":" + memberId + ",\"weekStartDate\":\"" + week + "\"}";
    }

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder request, long memberId, MemberRole role) {
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(memberId, role), UUID.randomUUID().toString());
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }
}
