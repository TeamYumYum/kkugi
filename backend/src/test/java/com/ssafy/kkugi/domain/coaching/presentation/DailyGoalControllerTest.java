package com.ssafy.kkugi.domain.coaching.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.coaching.model.ActivityLevel;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.DailyGoal;
import com.ssafy.kkugi.domain.coaching.model.DailyGoalRepository;
import com.ssafy.kkugi.domain.coaching.model.Gender;
import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.coaching.model.TargetCalculator;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.domain.member.application.MemberProfileQueryService;
import com.ssafy.kkugi.domain.member.application.MemberProfileSnapshot;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

// 플랜 T5~T12, T15. 하루 목표 조회의 응답(API 규약 4장), 404·400(3·5장), 자기 목표만(REQ-NF-02), 로그인 필수(6장).
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DailyGoalControllerTest {

    // 다른 테스트가 온보딩한 회원도 이벤트로 계획을 받으므로, 겹치지 않는 큰 회원 ID를 쓴다
    private static final long MEMBER_A = 900_001L;
    private static final long MEMBER_B = 900_002L;
    // 계획 생성은 새 트랜잭션이라 테스트가 끝나도 남는다. 복구 테스트만 이 회원을 쓴다
    private static final long MEMBER_RECOVERED = 900_003L;
    // 테스트 중 자정을 넘겨도 계획 시작일 안쪽이 되도록 열흘 전에 계획을 연다
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Seoul"));
    private static final LocalDate PLAN_START = TODAY.minusDays(10);
    private static final TargetCalculator CALCULATOR = new TargetCalculator();

    @Autowired private MockMvc mockMvc;
    @Autowired private CoachingPlanRepository planRepository;
    @Autowired private DailyGoalRepository goalRepository;
    @Autowired private JwtTokenService jwtTokenService;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockitoBean private MemberOnboardingStatus onboardingStatus;
    @MockitoBean private MemberProfileQueryService memberProfiles;

    @BeforeEach
    void onboardedMember() {
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(true);
    }

    @Test
    void getCreatesGoalFromPlan() throws Exception {
        CoachingPlan plan = savePlan(MEMBER_A, input(HealthGoal.LOSE), PLAN_START);

        mockMvc.perform(getGoal(MEMBER_A, TODAY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.goalDate").value(TODAY.toString()))
                .andExpect(jsonPath("$.data.targetKcal").value(plan.getTargetKcal().doubleValue()));

        assertThat(goalRepository.findByMemberIdAndGoalDate(MEMBER_A, TODAY)).isPresent();
        assertThat(goalRepository.findAll())
                .filteredOn(g -> g.getMemberId() == MEMBER_A)
                .hasSize(1);
    }

    @Test
    void goalKeepsValueAfterPlanChanges() throws Exception {
        LocalDate yesterday = TODAY.minusDays(1);
        CoachingPlan oldPlan = savePlan(MEMBER_A, input(HealthGoal.LOSE), PLAN_START);
        goalRepository.saveAndFlush(DailyGoal.of(oldPlan, yesterday, TODAY));
        planRepository.delete(oldPlan);
        CoachingPlan newPlan = savePlan(MEMBER_A, input(HealthGoal.GAIN), PLAN_START);
        assertThat(newPlan.getTargetKcal()).isNotEqualByComparingTo(oldPlan.getTargetKcal());

        mockMvc.perform(getGoal(MEMBER_A, yesterday))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.data.targetKcal").value(oldPlan.getTargetKcal().doubleValue()));
    }

    @Test
    void notFoundWithoutPlanOrProfile() throws Exception {
        mockMvc.perform(getGoal(MEMBER_A, TODAY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));

        assertThat(goalRepository.findByMemberIdAndGoalDate(MEMBER_A, TODAY)).isEmpty();
    }

    @Test
    void notFoundBeforePlanStart() throws Exception {
        savePlan(MEMBER_A, input(HealthGoal.LOSE), TODAY);

        mockMvc.perform(getGoal(MEMBER_A, TODAY.minusDays(1)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
    }

    @Test
    void rejectsFutureDate() throws Exception {
        savePlan(MEMBER_A, input(HealthGoal.LOSE), PLAN_START);

        mockMvc.perform(getGoal(MEMBER_A, TODAY.plusDays(2)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));

        assertThat(goalRepository.findByMemberIdAndGoalDate(MEMBER_A, TODAY.plusDays(2))).isEmpty();
    }

    @Test
    void rejectsBadDate() throws Exception {
        mockMvc.perform(authorized(get("/api/v1/daily-goals/2026-13-01"), MEMBER_A))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    @Test
    void recoversMissingPlan() throws Exception {
        given(memberProfiles.findProfile(MEMBER_RECOVERED))
                .willReturn(
                        Optional.of(
                                new MemberProfileSnapshot(
                                        "FEMALE",
                                        LocalDate.of(1996, 3, 1),
                                        new BigDecimal("160.0"),
                                        new BigDecimal("60.0"),
                                        "LOSE",
                                        "MODERATE")));

        mockMvc.perform(getGoal(MEMBER_RECOVERED, TODAY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.goalDate").value(TODAY.toString()));

        assertThat(planRepository.findByMemberIdAndEndedOnIsNull(MEMBER_RECOVERED))
                .get()
                .extracting(CoachingPlan::getStartedOn)
                .isEqualTo(TODAY);
        assertThat(goalRepository.findByMemberIdAndGoalDate(MEMBER_RECOVERED, TODAY)).isPresent();
    }

    @Test
    void ownGoalOnly() throws Exception {
        CoachingPlan planA = savePlan(MEMBER_A, input(HealthGoal.LOSE), PLAN_START);
        CoachingPlan planB = savePlan(MEMBER_B, input(HealthGoal.GAIN), PLAN_START);

        mockMvc.perform(getGoal(MEMBER_A, TODAY))
                .andExpect(
                        jsonPath("$.data.targetKcal").value(planA.getTargetKcal().doubleValue()));
        mockMvc.perform(getGoal(MEMBER_B, TODAY))
                .andExpect(
                        jsonPath("$.data.targetKcal").value(planB.getTargetKcal().doubleValue()));
    }

    @Test
    void readsPlanWithUnknownInputProperty() throws Exception {
        // MVP2에서 계산 입력이 늘어난 계획 행도 읽을 수 있어야 한다(리뷰 R2 F1)
        CoachingPlan plan = savePlan(MEMBER_A, input(HealthGoal.LOSE), PLAN_START);
        jdbcTemplate.update(
                "update program set calc_input = ? FORMAT JSON where id = ?",
                "{\"gender\":\"FEMALE\",\"birthDate\":\"1996-03-01\",\"heightCm\":160,"
                        + "\"weightKg\":60,\"healthGoal\":\"LOSE\",\"activityLevel\":\"MODERATE\","
                        + "\"aiModelVersion\":\"v2\"}",
                plan.getId());

        mockMvc.perform(getGoal(MEMBER_A, TODAY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.targetKcal").value(plan.getTargetKcal().doubleValue()));
    }

    @Test
    void requiresLogin() throws Exception {
        mockMvc.perform(get("/api/v1/daily-goals/" + TODAY)).andExpect(status().isUnauthorized());
    }

    @Test
    void apiDocsDescribeDailyGoal() throws Exception {
        String path = "$.paths['/api/v1/daily-goals/{goalDate}'].get";
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(path + ".operationId").value("getDailyGoal"))
                .andExpect(jsonPath(path + ".responses['200'].content").exists());
    }

    private CoachingPlan savePlan(long memberId, PlanInput input, LocalDate startedOn) {
        return planRepository.saveAndFlush(
                CoachingPlan.byFormula(memberId, input, CALCULATOR, startedOn));
    }

    private static PlanInput input(HealthGoal goal) {
        return new PlanInput(
                Gender.FEMALE,
                LocalDate.of(1996, 3, 1),
                new BigDecimal("160"),
                new BigDecimal("60"),
                goal,
                ActivityLevel.MODERATE);
    }

    private MockHttpServletRequestBuilder getGoal(long memberId, LocalDate date) {
        return authorized(get("/api/v1/daily-goals/" + date), memberId);
    }

    private MockHttpServletRequestBuilder authorized(
            MockHttpServletRequestBuilder request, long memberId) {
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(memberId, MemberRole.USER),
                        UUID.randomUUID().toString());
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }
}
