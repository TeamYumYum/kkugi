package com.ssafy.kkugi.domain.coaching.presentation;

import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.coaching.model.WeeklyReport;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.Comment;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.CommentSource;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.Diet;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.DietLevel;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.Macro;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.Nutrients;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.Weight;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.WeightTrend;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.Workout;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.WorkoutLevel;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportRepository;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

// 플랜 S15P31E101-460 T19~T21. 응답 모양(API 규약 4장), 400·404(5장), 자기 리포트만(REQ-NF-02).
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class WeeklyReportControllerTest {

    private static final long MEMBER_A = 1L;
    private static final long MEMBER_B = 2L;
    private static final String PATH = "/api/v1/weekly-reports/me";
    private static final LocalDate WEEK = LocalDate.of(2026, 11, 9);

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenService jwtTokenService;
    @Autowired private WeeklyReportRepository reports;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;

    // 테스트 application.yml이 운영 파일을 가리므로 운영 Jackson 설정만 가져온다(WeeklyWorkoutGoalControllerTest 선례)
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

    @BeforeEach
    void onboardedMember() {
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(true);
    }

    // T19
    @Test
    void 최신_리포트는_가장_최근_주이고_빈_칸은_null로_온다() throws Exception {
        reports.saveAndFlush(
                WeeklyReport.of(MEMBER_A, WEEK.minusWeeks(1), WEEK.minusWeeks(1), full()));
        reports.saveAndFlush(WeeklyReport.of(MEMBER_A, WEEK, WEEK.plusDays(3), empty()));

        mockMvc.perform(authorized(get(PATH + "/latest"), MEMBER_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.weekStartDate").value("2026-11-09"))
                .andExpect(jsonPath("$.data.periodStartDate").value("2026-11-12"))
                .andExpect(jsonPath("$.data.periodEndDate").value("2026-11-15"))
                .andExpect(jsonPath("$.data.diet.periodDays").value(4))
                .andExpect(jsonPath("$.data.diet.level").value("NO_RECORD"))
                .andExpect(jsonPath("$.data.diet", hasKey("avgIntakeKcal")))
                .andExpect(jsonPath("$.data.diet.avgIntakeKcal").value(nullValue()))
                .andExpect(jsonPath("$.data.nutrients.weakest").value(nullValue()))
                .andExpect(jsonPath("$.data.workout.level").value("NO_GOAL"))
                .andExpect(jsonPath("$.data.weight.trend").value("NO_RECORD"))
                .andExpect(jsonPath("$.data.comment.source").value("FIXED"));

        mockMvc.perform(authorized(get(PATH + "/" + WEEK.minusWeeks(1)), MEMBER_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.diet.avgIntakeKcal").value(1820))
                .andExpect(jsonPath("$.data.nutrients.proteinRate").value(72.0))
                .andExpect(jsonPath("$.data.nutrients.weakest").value("PROTEIN"))
                .andExpect(jsonPath("$.data.workout.countedCount").value(3))
                .andExpect(jsonPath("$.data.workout.level").value("MISSED"))
                .andExpect(jsonPath("$.data.weight.changeKg").value(-0.5))
                .andExpect(jsonPath("$.data.weight.trend").value("DOWN"))
                .andExpect(jsonPath("$.data.comment.text").value("식단을 잘 지켰어요."))
                .andExpect(jsonPath("$.data.comment.source").value("AI"));
    }

    // T20
    @Test
    void 월요일이_아니면_400이고_없는_주는_404다() throws Exception {
        mockMvc.perform(authorized(get(PATH + "/2026-11-10"), MEMBER_A))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        mockMvc.perform(authorized(get(PATH + "/" + WEEK), MEMBER_A))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
        mockMvc.perform(authorized(get(PATH + "/latest"), MEMBER_A))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
    }

    // T21
    @Test
    void 다른_회원의_리포트는_보이지_않는다() throws Exception {
        reports.saveAndFlush(WeeklyReport.of(MEMBER_B, WEEK, WEEK, full()));

        mockMvc.perform(authorized(get(PATH + "/" + WEEK), MEMBER_A))
                .andExpect(status().isNotFound());
        mockMvc.perform(authorized(get(PATH + "/latest"), MEMBER_A))
                .andExpect(status().isNotFound());
        mockMvc.perform(authorized(get(PATH + "/" + WEEK), MEMBER_B)).andExpect(status().isOk());
    }

    @Test
    void 로그인하지_않으면_401이다() throws Exception {
        mockMvc.perform(get(PATH + "/latest")).andExpect(status().isUnauthorized());
    }

    private static WeeklyReportContent full() {
        return new WeeklyReportContent(
                WeeklyReportContent.VERSION,
                new Diet(7, 5, 4, 1820, 1900, DietLevel.FAIR),
                new Nutrients(
                        new BigDecimal("104.0"),
                        new BigDecimal("72.0"),
                        new BigDecimal("95.0"),
                        Macro.PROTEIN),
                new Workout(3, 4, WorkoutLevel.MISSED),
                new Weight(
                        new BigDecimal("72.40"),
                        new BigDecimal("71.90"),
                        new BigDecimal("-0.50"),
                        WeightTrend.DOWN),
                new Comment("식단을 잘 지켰어요.", CommentSource.AI));
    }

    private static WeeklyReportContent empty() {
        return new WeeklyReportContent(
                WeeklyReportContent.VERSION,
                new Diet(4, 0, 0, null, null, DietLevel.NO_RECORD),
                new Nutrients(null, null, null, null),
                new Workout(null, null, WorkoutLevel.NO_GOAL),
                new Weight(null, null, null, WeightTrend.NO_RECORD),
                new Comment("기록해 봐요.", CommentSource.FIXED));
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
