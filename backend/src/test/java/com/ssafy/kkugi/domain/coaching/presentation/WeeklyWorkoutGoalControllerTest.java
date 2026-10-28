package com.ssafy.kkugi.domain.coaching.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoalRepository;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.io.IOException;
import java.time.DayOfWeek;
import java.time.LocalDate;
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
    private static final LocalDate THIS_WEEK =
            LocalDate.now(ZoneId.of("Asia/Seoul"))
                    .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenService jwtTokenService;
    @Autowired private WeeklyWorkoutGoalRepository repository;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;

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
