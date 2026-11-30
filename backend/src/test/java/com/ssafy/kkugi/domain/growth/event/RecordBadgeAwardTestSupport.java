package com.ssafy.kkugi.domain.growth.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doNothing;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.ssafy.kkugi.domain.growth.application.BadgeNotifier;
import com.ssafy.kkugi.domain.growth.application.FirstRecordBadgeAwarder;
import com.ssafy.kkugi.domain.growth.application.GrowthRecorder;
import com.ssafy.kkugi.domain.meal.application.MealClock;
import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

/**
 * 기록 이벤트로 뱃지를 지급하는 경로(플랜 S15P31E101-790 D7)를 실제 저장 API, 실제 발행 기록, 실제 지급으로 확인하는 테스트의 공통 준비다.
 *
 * <p>저장과 발행 기록이 실제로 커밋되어야 커밋 뒤 전달이 돈다. 그래서 테스트 메서드를 트랜잭션으로 감싸지 않고 앞뒤로 자기 행만 지운다. 같은 H2를 쓰는 다른 테스트도
 * 식사·운동을 저장하면 {@code event_publication} 줄을 남기므로, 줄은 {@code handler_id}와 본문의 회원으로 거른다.
 *
 * <p>저장 컨트롤러도 저장 뒤에 첫 기록 뱃지 지급을 시도한다({@link FirstRecordBadgeAwarder}). 핸들러가 지급하는지를 보려고 기본으로는 그 경로가
 * 아무것도 주지 않게 막는다. 두 경로가 겹치는 경우는 {@link #letControllerAwardToo()}로 풀어서 본다.
 */
@SpringBootTest
@AutoConfigureMockMvc
abstract class RecordBadgeAwardTestSupport {
    static final String ON_MEAL_RECORDED = "growth.badge-award-on-meal-recorded";
    static final String ON_MEAL_CHANGED = "growth.badge-award-on-meal-changed";
    static final String ON_WORKOUT_COMPLETED = "growth.badge-award-on-workout-completed";
    private static final String ON_FIRST_BADGE = "member.first-record-badge-notification";
    static final String ON_CUMULATIVE_BADGE = "member.cumulative-badge-notification";
    static final String LATENCY_METRIC = "kkugi.event.publication.latency";

    static final String DIET_FIRST = "DIET_FIRST_RECORD";
    static final String WORKOUT_FIRST = "WORKOUT_FIRST_RECORD";

    /** 이 테스트만의 누적 단계다. 끝나면 지운다. 정의를 남기면 뱃지 수를 세는 다른 테스트가 흔들린다 */
    static final String PROTEIN_500 = "DIET_PROTEIN_T790";

    static final String VOLUME_1000 = "WORKOUT_VOLUME_T790";

    private static final Pattern PAYLOAD_MEMBER = Pattern.compile("\"memberId\"\\s*:\\s*(\\d+)");
    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    @Autowired protected MockMvc mockMvc;
    @Autowired protected JwtTokenService jwtTokenService;
    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected FoodRepository foods;
    @Autowired protected ThreadPoolTaskExecutor eventExecutor;
    @Autowired protected MeterRegistry meterRegistry;
    @Autowired protected RecordBadgeAwardHandler handler;
    @MockitoBean protected MealClock mealClock;
    @MockitoBean protected MemberOnboardingStatus onboardingStatus;
    @MockitoBean protected BadgeNotifier badgeNotifier;
    @MockitoSpyBean protected FirstRecordBadgeAwarder firstRecordBadgeAwarder;
    @MockitoSpyBean protected GrowthRecorder recorder;

    /** 테스트 클래스마다 다른 회원을 쓴다. 발행 기록과 획득 행을 회원으로 거르기 때문이다 */
    abstract long member();

    @BeforeEach
    void stubCollaborators() {
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(true);
        given(mealClock.now()).willReturn(LocalDateTime.of(2026, 10, 20, 13, 0));
        doNothing().when(firstRecordBadgeAwarder).award(anyLong(), anyString());
    }

    @BeforeEach
    void seedBadges() {
        cleanRows();
        seed(DIET_FIRST, "첫 식사", "DIET", "FIRST_RECORD", 1);
        seed(WORKOUT_FIRST, "첫 운동", "WORKOUT", "FIRST_RECORD", 1);
        seed(PROTEIN_500, "단백질 500g 시험", "DIET", "PROTEIN_G", 500);
        seed(VOLUME_1000, "볼륨 1,000kg 시험", "WORKOUT", "VOLUME_KG", 1000);
    }

    @AfterEach
    void cleanRows() {
        // 남은 전달이 정리 뒤에 행을 다시 만들지 않게 실행기가 빌 때까지 기다린다
        EventExecutorIdle.waitFor(eventExecutor);
        long member = member();
        jdbc.update("delete from member_notification where member_id = ?", member);
        jdbc.update("delete from member_badge where member_id = ?", member);
        jdbc.update("delete from growth_member_lock where member_id = ?", member);
        jdbc.update(
                "delete from meal_item where meal_id in (select id from meal where member_id = ?)",
                member);
        jdbc.update("delete from meal where member_id = ?", member);
        jdbc.update("delete from food where source_id = ?", chickenSourceId());
        for (Publication row : memberPublications()) {
            jdbc.update("delete from event_publication where id = ?", row.id());
        }
        jdbc.update(
                "delete from member_badge where badge_id in (select id from badge where code in"
                        + " (?, ?))",
                PROTEIN_500,
                VOLUME_1000);
        jdbc.update("delete from badge where code in (?, ?)", PROTEIN_500, VOLUME_1000);
        cleanMore();
        jdbc.update("delete from member where id = ?", member);
    }

    /** 하위 클래스가 더 만든 행을 지운다 */
    void cleanMore() {}

    /** 저장 컨트롤러의 첫 기록 지급 시도를 되살린다. 핸들러와 겹쳐도 한 번만 지급되는지 볼 때 쓴다 */
    protected void letControllerAwardToo() {
        org.mockito.Mockito.reset(firstRecordBadgeAwarder);
    }

    private void seed(String code, String name, String category, String kind, int threshold) {
        jdbc.update(
                "insert into badge (code, name, description, category, condition_kind, threshold,"
                        + " created_at, updated_at) select ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP,"
                        + " CURRENT_TIMESTAMP where not exists (select 1 from badge where code = ?)",
                code,
                name,
                name,
                category,
                kind,
                threshold,
                code);
    }

    protected long badgeId(String code) {
        return jdbc.queryForObject("select id from badge where code = ?", Long.class, code);
    }

    /** 이미 받은 상태를 만든다. 지급기를 거치지 않고 획득 사실만 넣는다 */
    protected void alreadyEarned(String code) {
        jdbc.update(
                "insert into member_badge (member_id, badge_id, earned_at, evidence_streak_count,"
                        + " created_at) select ?, id, ?, 0, CURRENT_TIMESTAMP from badge where code = ?",
                member(),
                Timestamp.valueOf(LocalDateTime.of(2026, 10, 19, 12, 0)),
                code);
    }

    protected List<String> earnedCodes() {
        return jdbc.queryForList(
                "select b.code from member_badge mb join badge b on b.id = mb.badge_id"
                        + " where mb.member_id = ? order by b.code",
                String.class,
                member());
    }

    protected int earnedRows(String code) {
        return jdbc.queryForObject(
                "select count(*) from member_badge mb join badge b on b.id = mb.badge_id"
                        + " where mb.member_id = ? and b.code = ?",
                Integer.class,
                member(),
                code);
    }

    /** 이 테스트 회원의 Growth 지급 핸들러 발행 기록이다. 다른 테스트가 남긴 줄은 본문의 회원으로 걸러 낸다 */
    private List<Publication> memberPublications() {
        return jdbc
                .query(
                        "select id, handler_id, payload, processed_at from event_publication"
                                + " where handler_id in (?, ?, ?, ?, ?) order by id",
                        (rs, n) ->
                                new Publication(
                                        rs.getLong("id"),
                                        rs.getString("handler_id"),
                                        rs.getString("payload"),
                                        rs.getTimestamp("processed_at") != null),
                        ON_MEAL_RECORDED,
                        ON_MEAL_CHANGED,
                        ON_WORKOUT_COMPLETED,
                        ON_FIRST_BADGE,
                        ON_CUMULATIVE_BADGE)
                .stream()
                .filter(row -> row.memberId() == member())
                .toList();
    }

    protected List<Publication> publications() {
        return memberPublications().stream()
                .filter(row -> !ON_FIRST_BADGE.equals(row.handlerId()))
                .filter(row -> !ON_CUMULATIVE_BADGE.equals(row.handlerId()))
                .toList();
    }

    protected List<Publication> publications(String handlerId) {
        return publications().stream().filter(row -> row.handlerId().equals(handlerId)).toList();
    }

    /**
     * 이 회원에게 남은 누적 뱃지 알림 발행 기록 수다. 누적 뱃지는 지급 트랜잭션에서 알림 발행 기록을 한 줄 남긴다(S15P31E101-804). 그래서 지급 한 번에
     * 한 줄이다
     */
    protected long cumulativeNotices() {
        return memberPublications().stream()
                .filter(row -> ON_CUMULATIVE_BADGE.equals(row.handlerId()))
                .count();
    }

    /** 이 회원, 이 뱃지의 누적 뱃지 알림 발행 기록 수다 */
    protected long cumulativeNotices(String code) {
        Pattern badge = Pattern.compile("\"badgeId\"\\s*:\\s*" + badgeId(code) + "\\b");
        return memberPublications().stream()
                .filter(row -> ON_CUMULATIVE_BADGE.equals(row.handlerId()))
                .filter(row -> badge.matcher(row.payload()).find())
                .count();
    }

    protected long latencyCount(String handlerId) {
        Timer timer = meterRegistry.find(LATENCY_METRIC).tag("handler", handlerId).timer();
        return timer == null ? 0 : timer.count();
    }

    protected void awaitHandlers() {
        EventExecutorIdle.waitFor(eventExecutor);
    }

    protected void createInboxMember() {
        jdbc.update(
                "insert into member (id, status, role, created_at, updated_at)"
                        + " values (?, 'ACTIVE', 'USER', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                member());
    }

    protected void assertFirstMealNotification() {
        awaitHandlers();
        assertThat(
                        memberPublications().stream()
                                .filter(row -> ON_FIRST_BADGE.equals(row.handlerId()))
                                .toList())
                .singleElement()
                .satisfies(row -> assertThat(row.processed()).isTrue());
        assertThat(
                        jdbc.queryForList(
                                "select notification_key from member_notification where member_id = ?",
                                String.class,
                                member()))
                // S15P31E101-804. 누적 뱃지 알림도 같은 알림함에 남으므로 첫 식사 알림이 한 번인지만 본다
                .containsOnlyOnce("BADGE:" + badgeId(DIET_FIRST));
    }

    /** 100g당 단백질이 25g인 음식이다. 2,000g이면 단백질 500g이다 */
    protected long chicken() {
        return foods.save(
                        new Food(
                                chickenSourceId(),
                                "닭가슴살",
                                new NutritionPer100g(
                                        new BigDecimal("110"),
                                        new BigDecimal("0"),
                                        new BigDecimal("25"),
                                        new BigDecimal("1")),
                                100,
                                true))
                .getId();
    }

    private String chickenSourceId() {
        return "T790-CHICKEN-" + member();
    }

    protected ResultActions saveMeal(String uuid, int revision, long foodId, int grams)
            throws Exception {
        String body =
                "{\"clientUuid\":\"%s\",\"clientRevision\":%d,".formatted(uuid, revision)
                        + "\"eatenAt\":\"2026-10-20T12:30:00+09:00\",\"mealType\":\"LUNCH\","
                        + "\"items\":[{\"foodId\":%d,\"grams\":%d}]}".formatted(foodId, grams);
        return perform(post("/api/v1/meals"), body);
    }

    protected ResultActions changeMeal(long mealId, long foodId, int grams) throws Exception {
        String body =
                "{\"eatenAt\":\"2026-10-20T12:30:00+09:00\",\"mealType\":\"LUNCH\","
                        + "\"items\":[{\"foodId\":%d,\"grams\":%d}]}".formatted(foodId, grams);
        Long version =
                jdbc.queryForObject("select version from meal where id = ?", Long.class, mealId);
        return perform(
                patch("/api/v1/meals/" + mealId)
                        .header(
                                HttpHeaders.IF_MATCH,
                                String.valueOf(version == null ? 0L : version)),
                body);
    }

    protected ResultActions perform(MockHttpServletRequestBuilder request, String body)
            throws Exception {
        return mockMvc.perform(
                request.contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                "Bearer "
                                        + jwtTokenService.createAccessToken(
                                                new AuthenticatedMember(member(), MemberRole.USER),
                                                UUID.randomUUID().toString())));
    }

    protected static long idOf(ResultActions result) throws Exception {
        return MAPPER.readTree(
                        result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data")
                .path("id")
                .asLong();
    }

    protected static String json(Map<String, Object> body) {
        return MAPPER.writeValueAsString(body);
    }

    /** 발행 기록 한 줄에서 테스트가 보는 값이다 */
    record Publication(long id, String handlerId, String payload, boolean processed) {
        long memberId() {
            Matcher matcher = PAYLOAD_MEMBER.matcher(payload);
            if (!matcher.find()) {
                throw new IllegalStateException("발행 기록 본문에 memberId가 없다. payload=" + payload);
            }
            return Long.parseLong(matcher.group(1));
        }
    }
}
