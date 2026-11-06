package com.ssafy.kkugi.domain.coaching.presentation;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.coaching.application.CoachingPlanService;
import com.ssafy.kkugi.domain.coaching.model.ActivityLevel;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.Gender;
import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.coaching.model.TargetCalculator;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 플랜 S15P31E101-313 T12~T14. 응답 형식(API 규약 4장, 200 data null), 400 오류(5장), 자기 계획만(REQ-NF-02),
// 로그인·온보딩 필수(6장).
// 선택의 반영은 CoachingPlanRecalcTest가 본다. 여기서는 토큰의 회원과 고른 값이 그대로 넘어가는지만 본다.
@SpringBootTest
@AutoConfigureMockMvc
class CoachingPlanControllerTest {

    private static final long MEMBER_A = 1L;
    private static final String PATH = "/api/v1/coaching-plan/me/recalc-choice";
    private static final String PLAN_PATH = "/api/v1/coaching-plan/me";

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenService jwtTokenService;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;
    @MockitoBean private CoachingPlanService planService;

    // 테스트 application.yml이 운영 파일을 가리므로 운영 Jackson 설정만 가져온다. 없으면 2.5가 2로 잘려
    // 저장된다(RoutineControllerTest 선례)
    @DynamicPropertySource
    static void productionJacksonProperties(DynamicPropertyRegistry registry) throws IOException {
        for (var source :
                new YamlPropertySourceLoader()
                        .load(
                                "production-jackson",
                                new FileSystemResource("src/main/resources/application.yml"))) {
            if (source instanceof EnumerablePropertySource<?> properties) {
                for (String name : properties.getPropertyNames()) {
                    if (name.startsWith("spring.jackson.")) {
                        registry.add(name, () -> properties.getProperty(name));
                    }
                }
            }
        }
    }

    // 보호 API는 온보딩을 마친 회원만 부를 수 있다. 이 테스트의 회원은 DB에 없으므로 온보딩 완료로 둔다
    @BeforeEach
    void onboardedMember() {
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(true);
    }

    // T14. 지금 계획과 재계산 대기 여부를 돌려준다
    @Test
    void currentPlan() throws Exception {
        CoachingPlan plan =
                CoachingPlan.byFormula(
                        MEMBER_A,
                        new PlanInput(
                                Gender.FEMALE,
                                LocalDate.of(1996, 3, 1),
                                new BigDecimal("160"),
                                new BigDecimal("60"),
                                HealthGoal.LOSE,
                                ActivityLevel.MODERATE),
                        new TargetCalculator(),
                        LocalDate.of(2026, 10, 28));
        plan.requestRecalc(LocalDate.of(2026, 10, 28).atTime(9, 0));
        given(planService.current(MEMBER_A)).willReturn(plan);

        mockMvc.perform(authorized(get(PLAN_PATH), MEMBER_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.targetKcal").value(plan.getTargetKcal().doubleValue()))
                .andExpect(jsonPath("$.data.carbRatio").value(plan.getCarbRatio().doubleValue()))
                .andExpect(
                        jsonPath("$.data.proteinRatio").value(plan.getProteinRatio().doubleValue()))
                .andExpect(jsonPath("$.data.fatRatio").value(plan.getFatRatio().doubleValue()))
                .andExpect(jsonPath("$.data.startedOn").value("2026-10-28"))
                .andExpect(jsonPath("$.data.recalcPending").value(true));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void recalcChoice(boolean recalculate) throws Exception {
        mockMvc.perform(choose(MEMBER_A, "{\"recalculate\": " + recalculate + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").value(nullValue()));

        verify(planService).choose(MEMBER_A, recalculate);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"recalculate\": null}", "{\"recalculate\": \"yes\"}", ""})
    void rejectsInvalidChoice(String body) throws Exception {
        mockMvc.perform(choose(MEMBER_A, body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));

        verify(planService, never()).choose(anyLong(), anyBoolean());
    }

    @Test
    void requiresLoginAndOnboarding() throws Exception {
        mockMvc.perform(
                        post(PATH)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"recalculate\": true}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get(PLAN_PATH)).andExpect(status().isUnauthorized());
        given(onboardingStatus.isOnboarded(MEMBER_A)).willReturn(false);
        mockMvc.perform(choose(MEMBER_A, "{\"recalculate\": true}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("MEMBER_NOT_ONBOARDED"));
        mockMvc.perform(authorized(get(PLAN_PATH), MEMBER_A)).andExpect(status().isForbidden());

        verify(planService, never()).choose(anyLong(), anyBoolean());
        verify(planService, never()).current(anyLong());
    }

    // 플랜 S15P31E101-499 T12. 근거·추천값·직접 수정 범위를 돌려준다
    @Test
    void currentPlanShowsBasisAndRange() throws Exception {
        CoachingPlan plan = formulaPlan();
        given(planService.current(MEMBER_A)).willReturn(plan);

        mockMvc.perform(authorized(get(PLAN_PATH), MEMBER_A))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.data.recommendedKcal")
                                .value(plan.recommendedKcal().doubleValue()))
                .andExpect(jsonPath("$.data.manualTarget").value(false))
                .andExpect(
                        jsonPath("$.data.manualRange.minKcal").value(plan.manualRange().minKcal()))
                .andExpect(
                        jsonPath("$.data.manualRange.maxKcal").value(plan.manualRange().maxKcal()))
                .andExpect(
                        jsonPath("$.data.basis.estimatedTdeeKcal")
                                .value(plan.getBasis().estimatedTdeeKcal()))
                .andExpect(jsonPath("$.data.basis.holdReason").value(nullValue()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"COACHING_RECALC_UNAVAILABLE", "CONFLICT"})
    void recalcFailureIsReported(String code) throws Exception {
        ErrorCode error = ErrorCode.valueOf(code);
        willThrow(new BusinessException(error)).given(planService).choose(MEMBER_A, true);

        mockMvc.perform(choose(MEMBER_A, "{\"recalculate\": true}"))
                .andExpect(status().is(error.getStatus().value()))
                .andExpect(jsonPath("$.error.code").value(code));
    }

    @Test
    void changeTargetReturnsPlan() throws Exception {
        CoachingPlan plan = formulaPlan();
        given(planService.changeTarget(MEMBER_A, 1700)).willReturn(plan);

        mockMvc.perform(changeTarget(MEMBER_A, "{\"targetKcal\": 1700}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.targetKcal").value(plan.getTargetKcal().doubleValue()));
    }

    @Test
    void changeTargetOutOfRange() throws Exception {
        given(planService.changeTarget(MEMBER_A, 900))
                .willThrow(new BusinessException(ErrorCode.COACHING_TARGET_OUT_OF_RANGE));

        mockMvc.perform(changeTarget(MEMBER_A, "{\"targetKcal\": 900}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("COACHING_TARGET_OUT_OF_RANGE"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"targetKcal\": null}", "{\"targetKcal\": \"many\"}", ""})
    void changeTargetRejectsInvalidBody(String body) throws Exception {
        mockMvc.perform(changeTarget(MEMBER_A, body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));

        verify(planService, never()).changeTarget(anyLong(), anyInt());
    }

    private static CoachingPlan formulaPlan() {
        return CoachingPlan.byFormula(
                MEMBER_A,
                new PlanInput(
                        Gender.FEMALE,
                        LocalDate.of(1996, 3, 1),
                        new BigDecimal("160"),
                        new BigDecimal("60"),
                        HealthGoal.LOSE,
                        ActivityLevel.MODERATE),
                new TargetCalculator(),
                LocalDate.of(2026, 10, 28));
    }

    private MockHttpServletRequestBuilder changeTarget(long memberId, String body) {
        return authorized(
                put(PLAN_PATH + "/target").contentType(MediaType.APPLICATION_JSON).content(body),
                memberId);
    }

    private MockHttpServletRequestBuilder choose(long memberId, String body) {
        return authorized(
                post(PATH).contentType(MediaType.APPLICATION_JSON).content(body), memberId);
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
