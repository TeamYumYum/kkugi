package com.ssafy.kkugi.domain.growth.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ssafy.kkugi.domain.growth.application.GrowthToday;
import com.ssafy.kkugi.domain.growth.model.BadgeRepository;
import com.ssafy.kkugi.domain.growth.model.BadgeStreakKind;
import com.ssafy.kkugi.domain.growth.model.DailyJudgment;
import com.ssafy.kkugi.domain.growth.model.DailyJudgmentRepository;
import com.ssafy.kkugi.domain.growth.model.GrowthRecord;
import com.ssafy.kkugi.domain.growth.model.GrowthRecordRepository;
import com.ssafy.kkugi.domain.growth.model.MemberBadge;
import com.ssafy.kkugi.domain.growth.model.MemberBadgeRepository;
import com.ssafy.kkugi.domain.growth.model.StreakEntry;
import com.ssafy.kkugi.domain.growth.model.WeeklyJudgment;
import com.ssafy.kkugi.domain.growth.model.WeeklyJudgmentRepository;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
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

// 플랜 S15P31E101-143 T1~T6과 springdoc 대체 검증. GET /api/v1/growth/me의 응답 형식(API 규약 4장)과 인증(6장).
// 오늘은 10/21(수)로 고정하므로 이번 주는 10/19(월)부터다. 날짜는 2026년 한국 시간 기준이다.
@org.springframework.test.context.jdbc.Sql("/growth/badge-definitions.sql")
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class GrowthControllerTest {
    @org.springframework.beans.factory.annotation.Autowired
    protected MemberBadgeRepository memberBadgeRepository;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenService jwtTokenService;
    @Autowired private GrowthRecordRepository growthRecordRepository;
    @Autowired private DailyJudgmentRepository dailyJudgmentRepository;
    @Autowired private WeeklyJudgmentRepository weeklyJudgmentRepository;
    @Autowired private BadgeRepository badges;
    @MockitoBean private GrowthToday today;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;

    /**
     * 다른 테스트가 커밋해 남긴 성장 기록을 이 테스트 트랜잭션 안에서 비운다. 테스트가 끝나면 함께 롤백된다. 온보딩 테스트가 커밋하면 핸들러가 성장 기록을 만들고, 모든
     * 테스트가 같은 H2 메모리 DB를 쓰기 때문이다(리뷰 C2).
     */
    @BeforeEach
    void cleanGrowthTables() {
        memberBadgeRepository.deleteAllInBatch();
        dailyJudgmentRepository.deleteAllInBatch();
        weeklyJudgmentRepository.deleteAllInBatch();
        growthRecordRepository.deleteAllInBatch();
    }

    @BeforeEach
    void fixToday() {
        given(today.get()).willReturn(d(10, 21));
        // 보호 API는 온보딩을 마친 회원만 부를 수 있다(REQ-MEMBER-07). 이 테스트의 회원은 DB에 없으므로 온보딩 완료로 둔다
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(true);
    }

    private static LocalDate d(int month, int day) {
        return LocalDate.of(2026, month, day);
    }

    @Test
    void 성장_결과를_규약_형식으로_돌려준다() throws Exception {
        seedMemberOne();

        mockMvc.perform(authorized(get("/api/v1/growth/me"), 1L))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.started").value(true))
                .andExpect(jsonPath("$.data.startedOn").value("2026-09-28"))
                .andExpect(jsonPath("$.data.diet.currentDays").value(5))
                .andExpect(jsonPath("$.data.diet.longestDays").value(5))
                .andExpect(jsonPath("$.data.diet.lastJudgedOn").value("2026-10-20"))
                .andExpect(jsonPath("$.data.workout.currentWeeks").value(3))
                .andExpect(jsonPath("$.data.workout.longestWeeks").value(3))
                .andExpect(jsonPath("$.data.workout.lastWeekStartDate").value("2026-10-12"));
    }

    @Test
    void 이번_주는_월요일부터_오늘까지의_판정만_담는다() throws Exception {
        seedMemberOne();

        mockMvc.perform(authorized(get("/api/v1/growth/me"), 1L))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.diet.thisWeek.length()").value(2))
                .andExpect(jsonPath("$.data.diet.thisWeek[0].date").value("2026-10-19"))
                .andExpect(jsonPath("$.data.diet.thisWeek[0].achieved").value(true))
                .andExpect(jsonPath("$.data.diet.thisWeek[1].date").value("2026-10-20"))
                .andExpect(jsonPath("$.data.diet.thisWeek[1].achieved").value(true));
    }

    @Test
    void 이번_주_미달성도_그대로_담는다() throws Exception {
        seed(1L, List.of(hit(10, 19), miss(10, 20)), List.of());

        mockMvc.perform(authorized(get("/api/v1/growth/me"), 1L))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.diet.thisWeek.length()").value(2))
                .andExpect(jsonPath("$.data.diet.thisWeek[0].achieved").value(true))
                .andExpect(jsonPath("$.data.diet.thisWeek[1].date").value("2026-10-20"))
                .andExpect(jsonPath("$.data.diet.thisWeek[1].achieved").value(false))
                .andExpect(jsonPath("$.data.diet.currentDays").value(0))
                .andExpect(jsonPath("$.data.diet.longestDays").value(1));
    }

    @Test
    void 성장_기록이_없으면_빈_결과를_200으로_돌려준다() throws Exception {
        mockMvc.perform(authorized(get("/api/v1/growth/me"), 2L))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.started").value(false))
                .andExpect(jsonPath("$.data.startedOn").isEmpty())
                .andExpect(jsonPath("$.data.diet.currentDays").value(0))
                .andExpect(jsonPath("$.data.diet.longestDays").value(0))
                .andExpect(jsonPath("$.data.diet.lastJudgedOn").isEmpty())
                .andExpect(jsonPath("$.data.diet.thisWeek.length()").value(0))
                .andExpect(jsonPath("$.data.workout.currentWeeks").value(0))
                .andExpect(jsonPath("$.data.workout.longestWeeks").value(0))
                .andExpect(jsonPath("$.data.workout.lastWeekStartDate").isEmpty());
    }

    @Test
    void 다른_회원의_값을_섞지_않는다() throws Exception {
        seedMemberOne();
        seed(3L, List.of(miss(10, 20)), List.of());

        mockMvc.perform(authorized(get("/api/v1/growth/me"), 3L))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.diet.currentDays").value(0))
                .andExpect(jsonPath("$.data.diet.thisWeek.length()").value(1))
                .andExpect(jsonPath("$.data.diet.thisWeek[0].date").value("2026-10-20"))
                .andExpect(jsonPath("$.data.workout.currentWeeks").value(0));
    }

    @Test
    void 토큰이_없으면_401이다() throws Exception {
        mockMvc.perform(get("/api/v1/growth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    @Test
    void 새_조회도_무효토큰_온보딩전_탈퇴회원에게_노출하지_않는다() throws Exception {
        mockMvc.perform(
                        get("/api/v1/growth/me")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer invalid"))
                .andExpect(status().isUnauthorized());
        given(onboardingStatus.isOnboarded(1L)).willReturn(false);
        mockMvc.perform(authorized(get("/api/v1/growth/me"), 1L))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("MEMBER_NOT_ONBOARDED"));
        given(onboardingStatus.isWithdrawn(1L)).willReturn(true);
        mockMvc.perform(authorized(get("/api/v1/growth/me"), 1L))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("MEMBER_WITHDRAWN"));
    }

    @Test
    void 저장된_본인_획득시각과_판정만_표시한다() throws Exception {
        seedMemberOne();
        var badge = badges.findAllByOrderByCategoryAscThresholdAscCodeAsc().getFirst();
        memberBadgeRepository.saveAndFlush(
                MemberBadge.awardStreak(
                        1L, badge, BadgeStreakKind.DIET, 3, LocalDateTime.of(2026, 10, 20, 0, 5)));
        weeklyJudgmentRepository.saveAndFlush(WeeklyJudgment.recovered(1L, d(10, 19)));
        mockMvc.perform(authorized(get("/api/v1/growth/me"), 1L))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.today").value("2026-10-21"))
                .andExpect(jsonPath("$.data.badges.length()").value(8))
                .andExpect(jsonPath("$.data.badges[0].code").value("DIET_STREAK_3_DAYS"))
                .andExpect(jsonPath("$.data.badges[4].code").value("WORKOUT_STREAK_1_WEEKS"))
                .andExpect(jsonPath("$.data.badges[4].conditionKind").value("STREAK_WEEKS"))
                .andExpect(jsonPath("$.data.badges[4].earnedAt").value(nullValue()))
                .andExpect(jsonPath("$.data.badges[0].earnedAt").value("2026-10-20T00:05:00+09:00"))
                .andExpect(jsonPath("$.data.badges[1].earnedAt").value(nullValue()))
                .andExpect(jsonPath("$.data.path.from").value("2026-09-28"))
                .andExpect(jsonPath("$.data.path.to").value("2026-10-21"))
                .andExpect(jsonPath("$.data.path.days[-1].dietAchieved").value(nullValue()))
                .andExpect(jsonPath("$.data.path.weeklyGoals[-1].achieved").value(true))
                .andExpect(jsonPath("$.data.path.weeklyGoals[-1].recovered").value(true))
                .andExpect(jsonPath("$.data.path.weeklyGoals[-1].achievedOn").doesNotExist());
        mockMvc.perform(authorized(get("/api/v1/growth/me"), 2L))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.badges[0].earnedAt").value(nullValue()))
                .andExpect(jsonPath("$.data.path.from").value(nullValue()))
                .andExpect(jsonPath("$.data.path.to").value(nullValue()))
                .andExpect(jsonPath("$.data.path.days.length()").value(0))
                .andExpect(jsonPath("$.data.path.weeklyGoals.length()").value(0));
        assertThat(memberBadgeRepository.findAllByMemberIdOrderByIdAsc(1L)).hasSize(1);
    }

    @Test
    void API_문서에_경로와_null이_될_수_있는_필드가_나온다() throws Exception {
        String body =
                mockMvc.perform(get("/v3/api-docs"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        JsonNode docs = new ObjectMapper().readTree(body);

        assertThat(docs.path("paths").has("/api/v1/growth/me")).isTrue();
        JsonNode schemas = docs.path("components").path("schemas");
        assertThat(nullable(schemas.path("GrowthSummaryResponse"), "startedOn")).isTrue();
        assertThat(nullable(schemas.path("DietStreakResponse"), "lastJudgedOn")).isTrue();
        assertThat(nullable(schemas.path("WorkoutStreakResponse"), "lastWeekStartDate")).isTrue();
        assertThat(nullable(schemas.path("DietStreakResponse"), "currentDays")).isFalse();

        // 리뷰 C4. 모든 필드가 required여야 생성되는 웹·Android DTO가 선택 필드가 되지 않는다.
        // null이 될 수 있는 필드도 키는 항상 온다(API 규약 4장 "null 필드는 생략하지 않는다")
        assertThat(required(schemas.path("GrowthSummaryResponse")))
                .containsExactlyInAnyOrder(
                        "started", "startedOn", "diet", "workout", "today", "badges", "path");
        assertThat(required(schemas.path("DietStreakResponse")))
                .containsExactlyInAnyOrder(
                        "currentDays", "longestDays", "lastJudgedOn", "thisWeek");
        assertThat(required(schemas.path("DayResultResponse")))
                .containsExactlyInAnyOrder("date", "achieved");
        assertThat(required(schemas.path("WorkoutStreakResponse")))
                .containsExactlyInAnyOrder("currentWeeks", "longestWeeks", "lastWeekStartDate");
        assertThat(required(schemas.path("GrowthBadgeResponse")))
                .containsExactlyInAnyOrder(
                        "code",
                        "name",
                        "description",
                        "category",
                        "conditionKind",
                        "threshold",
                        "earnedAt");
        assertThat(required(schemas.path("GrowthPathResponse")))
                .containsExactlyInAnyOrder("from", "to", "days", "weeklyGoals");
        assertThat(required(schemas.path("GrowthPathDayResponse")))
                .containsExactlyInAnyOrder("date", "dietAchieved");
        assertThat(required(schemas.path("GrowthPathWeekResponse")))
                .containsExactlyInAnyOrder("weekStartDate", "achieved", "recovered");
        assertThat(nullable(schemas.path("GrowthBadgeResponse"), "earnedAt")).isTrue();
        assertThat(nullable(schemas.path("GrowthPathResponse"), "from")).isTrue();
        assertThat(nullable(schemas.path("GrowthPathResponse"), "to")).isTrue();
        assertThat(nullable(schemas.path("GrowthPathDayResponse"), "dietAchieved")).isTrue();
        assertThat(nullable(schemas.path("GrowthPathWeekResponse"), "achieved")).isTrue();
        assertThat(nullable(schemas.path("GrowthPathWeekResponse"), "recovered")).isFalse();
    }

    private static List<String> required(JsonNode schema) {
        List<String> names = new ArrayList<>();
        schema.path("required").forEach(name -> names.add(name.asText()));
        return names;
    }

    /** OpenAPI 3.0의 {@code nullable: true}와 3.1의 {@code type: [..., "null"]}를 모두 받아들인다. */
    private static boolean nullable(JsonNode schema, String property) {
        JsonNode field = schema.path("properties").path(property);
        if (field.path("nullable").asBoolean(false)) {
            return true;
        }
        JsonNode type = field.path("type");
        if (type.isArray()) {
            for (JsonNode t : type) {
                if ("null".equals(t.asText())) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 회원1: 9/28 시작, 하루 10/16~10/20 달성(10/18은 지난주 일요일), 주간 9/28·10/5·10/12 시작 주 달성. */
    private void seedMemberOne() {
        seed(
                1L,
                List.of(hit(10, 16), hit(10, 17), hit(10, 18), hit(10, 19), hit(10, 20)),
                List.of(hit(9, 28), hit(10, 5), hit(10, 12)));
    }

    /** 판정 기록을 저장하고, 그 기록으로 센 성장 기록을 만든다. 성장 시작과 같은 셈법이다(모델 문서 규칙 13). */
    private void seed(long memberId, List<StreakEntry> daily, List<StreakEntry> weekly) {
        for (StreakEntry entry : daily) {
            dailyJudgmentRepository.save(
                    DailyJudgment.record(memberId, entry.on(), entry.achieved()));
        }
        for (StreakEntry entry : weekly) {
            weeklyJudgmentRepository.save(
                    WeeklyJudgment.record(memberId, entry.on(), entry.achieved()));
        }
        growthRecordRepository.saveAndFlush(
                GrowthRecord.start(
                        memberId, d(9, 28), new ArrayList<>(daily), new ArrayList<>(weekly)));
    }

    private static StreakEntry hit(int month, int day) {
        return new StreakEntry(d(month, day), true);
    }

    private static StreakEntry miss(int month, int day) {
        return new StreakEntry(d(month, day), false);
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
