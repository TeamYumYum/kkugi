package com.ssafy.kkugi.domain.coaching.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoal;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoalCount;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoalRepository;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutJudgment;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutJudgmentRepository;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.domain.workout.application.WorkoutRecordQueryService;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.io.IOException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import org.springframework.transaction.annotation.Transactional;

// 플랜 S15P31E101-258 T10~T13. 응답 형식(API 규약 4장), 400 오류(5장), 자기 목표만(REQ-NF-02), 로그인 필수(6장).
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class WeeklyWorkoutGoalControllerTest {

    private static final long MEMBER_A = 1L;
    private static final long MEMBER_B = 2L;
    private static final String PATH = "/api/v1/weekly-workout-goal/me";
    private static final String HISTORY_PATH = PATH + "/history";
    private static final LocalDate THIS_WEEK =
            LocalDate.now(ZoneId.of("Asia/Seoul"))
                    .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenService jwtTokenService;
    @Autowired private WeeklyWorkoutGoalRepository repository;
    @Autowired private WeeklyWorkoutJudgmentRepository judgments;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;
    @MockitoBean private WorkoutRecordQueryService workouts;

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

    @Test
    void putThenGet() throws Exception {
        mockMvc.perform(putGoal(MEMBER_A, "{\"targetCount\": 3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.configured").value(true))
                .andExpect(jsonPath("$.data.thisWeek.weekStartDate").value(THIS_WEEK.toString()))
                .andExpect(jsonPath("$.data.thisWeek.targetCount").value(1))
                .andExpect(jsonPath("$.data.thisWeek.firstWeek").value(true))
                .andExpect(
                        jsonPath("$.data.nextWeek.weekStartDate")
                                .value(THIS_WEEK.plusWeeks(1).toString()))
                .andExpect(jsonPath("$.data.nextWeek.targetCount").value(3))
                .andExpect(jsonPath("$.data.nextWeek.firstWeek").value(false));

        mockMvc.perform(putGoal(MEMBER_A, "{\"targetCount\": 5}")).andExpect(status().isOk());

        mockMvc.perform(authorized(get(PATH), MEMBER_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.thisWeek.targetCount").value(1))
                .andExpect(jsonPath("$.data.nextWeek.targetCount").value(5));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "{\"targetCount\": 0}|WEEKLY_WORKOUT_GOAL_OUT_OF_RANGE",
                "{\"targetCount\": 8}|WEEKLY_WORKOUT_GOAL_OUT_OF_RANGE",
                "{\"targetCount\": 2.5}|INVALID_INPUT",
                "{\"targetCount\": null}|INVALID_INPUT",
                "{}|INVALID_INPUT",
                "|INVALID_INPUT"
            })
    void rejectsOutOfRange(String body, String code) throws Exception {
        mockMvc.perform(putGoal(MEMBER_A, body == null ? "" : body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(code));

        assertThat(repository.existsByMemberId(MEMBER_A)).isFalse();
    }

    // 플랜 S15P31E101-279 T7. 응답에 이번 주 진행이 있고, 정한 적이 없으면 null이다
    @Test
    void progressInResponse() throws Exception {
        mockMvc.perform(putGoal(MEMBER_A, "{\"targetCount\": 3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.progress.countedCount").value(0))
                .andExpect(jsonPath("$.data.progress.achieved").value(false));

        mockMvc.perform(authorized(get(PATH), MEMBER_A))
                .andExpect(jsonPath("$.data.progress.countedCount").value(0));
        mockMvc.perform(authorized(get(PATH), MEMBER_B))
                .andExpect(jsonPath("$.data.configured").value(false))
                // 계약은 필수이면서 null 가능이다. 필드가 빠지는 것이 아니라 null로 와야 한다(리뷰 R2 F2)
                .andExpect(jsonPath("$.data", hasKey("progress")))
                .andExpect(jsonPath("$.data.progress").value(nullValue()));
    }

    @Test
    void getHistoryIsRequiredAndNullableResultsBelongToCaller() throws Exception {
        judgments.saveAndFlush(
                WeeklyWorkoutJudgment.of(MEMBER_B, THIS_WEEK, 0, 3, LocalDateTime.now()));

        mockMvc.perform(authorized(get(HISTORY_PATH), MEMBER_A))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.data.from")
                                .value(
                                        LocalDate.now(ZoneId.of("Asia/Seoul"))
                                                .minusDays(30)
                                                .toString()))
                .andExpect(
                        jsonPath("$.data.to")
                                .value(LocalDate.now(ZoneId.of("Asia/Seoul")).toString()))
                .andExpect(jsonPath("$.data.weeks[-1]", hasKey("achieved")))
                .andExpect(jsonPath("$.data.weeks[-1].achieved").value(nullValue()))
                .andExpect(jsonPath("$.data.configured").doesNotExist())
                .andExpect(jsonPath("$.data.progress").doesNotExist());
        mockMvc.perform(authorized(get(HISTORY_PATH), MEMBER_B))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.weeks[-1].achieved").value(false))
                .andExpect(jsonPath("$.data.weeks[-1]", hasKey("achievedOn")))
                .andExpect(jsonPath("$.data.weeks[-1].achievedOn").value(nullValue()));
    }

    @Test
    void failedHistoryDoesNotBreakGoalOrAddPastReads() throws Exception {
        repository.saveAndFlush(
                WeeklyWorkoutGoal.from(
                        MEMBER_A, THIS_WEEK.minusWeeks(2), WeeklyWorkoutGoalCount.of(3)));
        judgments.saveAndFlush(
                WeeklyWorkoutJudgment.of(
                        MEMBER_A, THIS_WEEK.minusWeeks(1), 3, 3, LocalDateTime.now()));
        given(workouts.weeklyActivities(anyLong(), any()))
                .willThrow(new IllegalStateException("workout unavailable"));

        mockMvc.perform(authorized(get(PATH), MEMBER_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.configured").value(true))
                .andExpect(jsonPath("$.data.thisWeek.targetCount").value(3))
                .andExpect(jsonPath("$.data.nextWeek.targetCount").value(3))
                .andExpect(jsonPath("$.data", hasKey("progress")))
                .andExpect(jsonPath("$.data.progress").value(nullValue()))
                .andExpect(jsonPath("$.data.history").doesNotExist());
        verify(workouts, never()).weeklyActivities(MEMBER_A, THIS_WEEK.minusWeeks(1));

        mockMvc.perform(authorized(get(HISTORY_PATH), MEMBER_A))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error.code").value("INTERNAL_ERROR"));
        verify(workouts).weeklyActivities(MEMBER_A, THIS_WEEK.minusWeeks(1));
    }

    @Test
    void historyDoesNotReadCurrentProgressForConfiguredGoal() throws Exception {
        repository.saveAndFlush(
                WeeklyWorkoutGoal.from(
                        MEMBER_A, THIS_WEEK.minusWeeks(2), WeeklyWorkoutGoalCount.of(3)));

        mockMvc.perform(authorized(get(HISTORY_PATH), MEMBER_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.weeks").isArray());

        verify(workouts, never()).weeklyActivities(anyLong(), any());
    }

    // 플랜 S15P31E101-643 T13. 판정이 있는 주는 판정의 목표 횟수를, 없는 주는 null을 준다. 판정의 인정 횟수는 내보내지 않는다
    @Test
    void historyReturnsCounts() throws Exception {
        LocalDate lastWeek = THIS_WEEK.minusWeeks(1);
        judgments.saveAndFlush(
                WeeklyWorkoutJudgment.of(
                        MEMBER_A, lastWeek, 1, 3, lastWeek.plusWeeks(1).atTime(0, 1)));
        judgments.saveAndFlush(
                WeeklyWorkoutJudgment.of(
                        MEMBER_B, THIS_WEEK, 5, 5, THIS_WEEK.plusDays(1).atTime(9, 0)));

        String judged = "$.data.weeks[?(@.weekStartDate == '" + lastWeek + "')]";
        String current = "$.data.weeks[?(@.weekStartDate == '" + THIS_WEEK + "')]";
        mockMvc.perform(authorized(get(HISTORY_PATH), MEMBER_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath(judged + ".achieved").value(false))
                .andExpect(jsonPath(judged).value(contains(not(hasKey("countedCount")))))
                .andExpect(jsonPath(judged + ".targetCount").value(3))
                .andExpect(jsonPath(current).value(contains(hasKey("targetCount"))))
                .andExpect(jsonPath(current + ".achieved").value(contains(nullValue())))
                .andExpect(jsonPath(current + ".targetCount").value(contains(nullValue())));
    }

    @Test
    void ownGoalOnly() throws Exception {
        mockMvc.perform(putGoal(MEMBER_B, "{\"targetCount\": 4}")).andExpect(status().isOk());

        mockMvc.perform(authorized(get(PATH), MEMBER_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.configured").value(false))
                .andExpect(jsonPath("$.data.thisWeek").doesNotExist())
                .andExpect(jsonPath("$.data.nextWeek").doesNotExist());
    }

    @Test
    void requiresLogin() throws Exception {
        mockMvc.perform(get(PATH)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(HISTORY_PATH)).andExpect(status().isUnauthorized());
        mockMvc.perform(
                        put(PATH)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"targetCount\": 3}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void requiresOnboarding() throws Exception {
        given(onboardingStatus.isOnboarded(MEMBER_A)).willReturn(false);

        mockMvc.perform(authorized(get(PATH), MEMBER_A))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("MEMBER_NOT_ONBOARDED"));
        mockMvc.perform(putGoal(MEMBER_A, "{\"targetCount\": 3}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(authorized(get(HISTORY_PATH), MEMBER_A))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("MEMBER_NOT_ONBOARDED"));

        assertThat(repository.existsByMemberId(MEMBER_A)).isFalse();
    }

    private MockHttpServletRequestBuilder putGoal(long memberId, String body) {
        return authorized(
                put(PATH).contentType(MediaType.APPLICATION_JSON).content(body), memberId);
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
