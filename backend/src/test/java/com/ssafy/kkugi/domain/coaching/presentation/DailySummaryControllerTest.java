package com.ssafy.kkugi.domain.coaching.presentation;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.coaching.model.ActivityLevel;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.Gender;
import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.coaching.model.TargetCalculator;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.domain.member.application.MemberProfileQueryService;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

// 플랜 T1~T9. 그날 칼로리 요약의 계산(REQ-COACH-04), 식사 반영(REQ-COACH-05), 목표 준비 중(REQ-HOME-03), 자기
// 요약만(REQ-NF-02).
// Meal 섭취는 공개 조회를 대역으로 바꿔 정한다. 실제 Meal 합계와의 연결은 compose에서 확인한다(플랜 3장 대체 검증).
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DailySummaryControllerTest {

    // 다른 테스트가 온보딩한 회원도 이벤트로 계획을 받으므로, 겹치지 않는 큰 회원 ID를 쓴다
    private static final long MEMBER_A = 910_001L;
    private static final long MEMBER_B = 910_002L;
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Seoul"));
    private static final LocalDate PLAN_START = TODAY.minusDays(10);
    private static final TargetCalculator CALCULATOR = new TargetCalculator();

    @Autowired private MockMvc mockMvc;
    @Autowired private CoachingPlanRepository planRepository;
    @Autowired private JwtTokenService jwtTokenService;

    @MockitoBean private MemberOnboardingStatus onboardingStatus;
    @MockitoBean private MemberProfileQueryService memberProfiles;
    @MockitoBean private MealQueryService mealQueryService;

    @BeforeEach
    void onboardedMember() {
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(true);
    }

    @Test
    void summaryWithGoal() throws Exception {
        CoachingPlan plan = savePlan(MEMBER_A, HealthGoal.LOSE);
        given(mealQueryService.dailyIntakeKcal(MEMBER_A, TODAY)).willReturn(650);
        BigDecimal target = plan.getTargetKcal();

        mockMvc.perform(getSummary(MEMBER_A, TODAY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.date").value(TODAY.toString()))
                .andExpect(jsonPath("$.data.goalReady").value(true))
                .andExpect(jsonPath("$.data.targetKcal").value(target.doubleValue()))
                .andExpect(jsonPath("$.data.intakeKcal").value(650))
                .andExpect(
                        jsonPath("$.data.remainingKcal")
                                .value(target.subtract(BigDecimal.valueOf(650)).doubleValue()))
                .andExpect(jsonPath("$.data.asOf").exists());
    }

    @Test
    void overEatingGivesNegative() throws Exception {
        CoachingPlan plan = savePlan(MEMBER_A, HealthGoal.LOSE);
        int intake = plan.getTargetKcal().intValue() + 300;
        given(mealQueryService.dailyIntakeKcal(MEMBER_A, TODAY)).willReturn(intake);

        mockMvc.perform(getSummary(MEMBER_A, TODAY))
                .andExpect(
                        jsonPath("$.data.remainingKcal")
                                .value(
                                        plan.getTargetKcal()
                                                .subtract(BigDecimal.valueOf(intake))
                                                .doubleValue()));
    }

    @Test
    void noIntakeYet() throws Exception {
        CoachingPlan plan = savePlan(MEMBER_A, HealthGoal.LOSE);
        given(mealQueryService.dailyIntakeKcal(MEMBER_A, TODAY)).willReturn(0);

        mockMvc.perform(getSummary(MEMBER_A, TODAY))
                .andExpect(jsonPath("$.data.intakeKcal").value(0))
                .andExpect(
                        jsonPath("$.data.remainingKcal").value(plan.getTargetKcal().doubleValue()));
    }

    @Test
    void goalNotReady() throws Exception {
        // 계획도 프로필도 없어 하루 목표를 만들 수 없다. 오류 대신 준비 중이고 섭취는 그대로 보인다
        given(mealQueryService.dailyIntakeKcal(MEMBER_A, TODAY)).willReturn(300);

        mockMvc.perform(getSummary(MEMBER_A, TODAY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.goalReady").value(false))
                .andExpect(jsonPath("$.data.targetKcal").value(nullValue()))
                .andExpect(jsonPath("$.data.remainingKcal").value(nullValue()))
                .andExpect(jsonPath("$.data.intakeKcal").value(300));
    }

    @Test
    void goalNotReadyBeforePlanStart() throws Exception {
        // MVP1에서 목표 준비 중이 실제로 나오는 경우: 계획 시작일 전 날짜
        savePlan(MEMBER_A, HealthGoal.LOSE);
        LocalDate beforeStart = PLAN_START.minusDays(1);
        given(mealQueryService.dailyIntakeKcal(MEMBER_A, beforeStart)).willReturn(400);

        mockMvc.perform(getSummary(MEMBER_A, beforeStart))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.goalReady").value(false))
                .andExpect(jsonPath("$.data.targetKcal").value(nullValue()))
                .andExpect(jsonPath("$.data.intakeKcal").value(400));
    }

    @Test
    void reflectsNewIntake() throws Exception {
        CoachingPlan plan = savePlan(MEMBER_A, HealthGoal.LOSE);
        given(mealQueryService.dailyIntakeKcal(MEMBER_A, TODAY)).willReturn(650).willReturn(1100);

        mockMvc.perform(getSummary(MEMBER_A, TODAY))
                .andExpect(jsonPath("$.data.intakeKcal").value(650));
        mockMvc.perform(getSummary(MEMBER_A, TODAY))
                .andExpect(jsonPath("$.data.intakeKcal").value(1100))
                .andExpect(
                        jsonPath("$.data.remainingKcal")
                                .value(
                                        plan.getTargetKcal()
                                                .subtract(BigDecimal.valueOf(1100))
                                                .doubleValue()));
    }

    @Test
    void rejectsFutureDate() throws Exception {
        savePlan(MEMBER_A, HealthGoal.LOSE);

        mockMvc.perform(getSummary(MEMBER_A, TODAY.plusDays(2)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        verify(mealQueryService, never()).dailyIntakeKcal(anyLong(), eq(TODAY.plusDays(2)));
    }

    @Test
    void ownSummaryOnly() throws Exception {
        CoachingPlan planA = savePlan(MEMBER_A, HealthGoal.LOSE);
        savePlan(MEMBER_B, HealthGoal.GAIN);
        given(mealQueryService.dailyIntakeKcal(MEMBER_A, TODAY)).willReturn(500);

        mockMvc.perform(getSummary(MEMBER_A, TODAY))
                .andExpect(jsonPath("$.data.targetKcal").value(planA.getTargetKcal().doubleValue()))
                .andExpect(jsonPath("$.data.intakeKcal").value(500));
        verify(mealQueryService).dailyIntakeKcal(MEMBER_A, TODAY);
        verify(mealQueryService, never()).dailyIntakeKcal(eq(MEMBER_B), eq(TODAY));
    }

    @Test
    void requiresLogin() throws Exception {
        mockMvc.perform(get("/api/v1/daily-summaries/" + TODAY))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void apiDocsDescribeDailySummary() throws Exception {
        String path = "$.paths['/api/v1/daily-summaries/{date}'].get";
        String schema = "$.components.schemas.DailySummaryResponse.properties";
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(path + ".operationId").value("getDailySummary"))
                .andExpect(jsonPath(path + ".responses['200'].content").exists())
                // 목표 준비 중이면 null을 보내므로 폰 생성 타입이 null을 받아야 한다(OpenAPI 3.1 형식)
                .andExpect(jsonPath(schema + ".targetKcal.type", hasItem("null")))
                .andExpect(jsonPath(schema + ".remainingKcal.type", hasItem("null")));
    }

    private CoachingPlan savePlan(long memberId, HealthGoal goal) {
        return planRepository.saveAndFlush(
                CoachingPlan.byFormula(
                        memberId,
                        new PlanInput(
                                Gender.FEMALE,
                                LocalDate.of(1996, 3, 1),
                                new BigDecimal("160"),
                                new BigDecimal("60"),
                                goal,
                                ActivityLevel.MODERATE),
                        CALCULATOR,
                        PLAN_START));
    }

    private MockHttpServletRequestBuilder getSummary(long memberId, LocalDate date) {
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(memberId, MemberRole.USER),
                        UUID.randomUUID().toString());
        return get("/api/v1/daily-summaries/" + date)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }
}
