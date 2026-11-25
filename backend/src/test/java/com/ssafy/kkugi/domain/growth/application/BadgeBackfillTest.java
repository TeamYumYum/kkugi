package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.meal.application.MealCommandService;
import com.ssafy.kkugi.domain.meal.application.MealItemCommand;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.domain.meal.application.MealSaveCommand;
import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.domain.workout.application.WorkoutRecordQueryService;
import com.ssafy.kkugi.global.event.CumulativeBadgePublications;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import com.ssafy.kkugi.global.event.FirstRecordBadgePublications;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * 새 뱃지 정의를 기존 회원에게 지급하는 서버 시작 처리와 매일 실행을 본다. 플랜 S15P31E101-790 T23–T29(D12).
 *
 * <p>실제 DB(H2)에 실제로 커밋한다. 처리가 트랜잭션 밖에서 지급을 부르기 때문에 테스트 메서드를 트랜잭션으로 감싸지 않고 앞뒤로 자기 행만 지운다.
 *
 * <p>처리는 성장 기록이 있는 회원 전체를 돈다. 같은 H2를 쓰는 다른 테스트가 남긴 회원도 대상이 되므로, 이 테스트의 회원 ID 범위 밖은 조건 확인이 빈 목록을
 * 돌려주게 막고 단언도 자기 회원과 자기 정의로만 한다. 다른 테스트가 남긴 정의는 시작할 때 확인함으로 바꿔 두어, 시작 상태의 {@code backfilled_at}을 이
 * 테스트가 정한다.
 *
 * <p>누적 단백질 합계는 Meal 공개 조회의 대역으로 정한다. 첫 기록(T28)은 실제 식사 저장으로 만든다. 지급 여부는 {@code member_badge}와 누적 뱃지
 * 알림 발행 기록으로 본다(S15P31E101-804).
 */
@SpringBootTest
class BadgeBackfillTest {
    private static final long OVER = 790_501L;
    private static final long UNDER = 790_502L;
    private static final long ALSO_OVER = 790_503L;
    private static final long MEAL_ONLY = 790_504L;
    private static final long NO_RECORD = 790_505L;
    private static final long RANGE_FROM = 790_500L;
    private static final long RANGE_TO = 790_599L;

    /** 이 테스트만의 정의다. 끝나면 지운다. 정의를 남기면 뱃지 수를 세는 다른 테스트가 흔들린다 */
    private static final String PROTEIN_500 = "DIET_PROTEIN_T790_BF";

    /** 분류를 실제 묶음과 다르게 둔다. 실제 묶음에 단계를 더하면 마일스톤 정의 검사가 실패한다 */
    private static final String STREAK_ONLY = "T790_BF_STREAK";

    private static final String DIET_FIRST = "DIET_FIRST_RECORD";
    private static final String WORKOUT_FIRST = "WORKOUT_FIRST_RECORD";
    private static final String FOOD_SOURCE_ID = "T790-BF-CHICKEN";

    @Autowired private BadgeBackfillService backfill;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MealCommandService mealCommands;
    @Autowired private FoodRepository foods;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @MockitoBean private BadgeNotifier badgeNotifier;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;
    @MockitoSpyBean private BadgeAwarder badgeAwarder;
    @MockitoSpyBean private RecordBadgeAwardService recordAwardService;
    @MockitoSpyBean private GrowthRecorder recorder;
    @MockitoSpyBean private MealQueryService meals;
    @MockitoSpyBean private WorkoutRecordQueryService workouts;

    @BeforeEach
    void prepare() {
        cleanRows();
        // 다른 테스트가 남긴 정의는 이미 확인한 것으로 둔다
        jdbc.update(
                "update badge set backfilled_at = CURRENT_TIMESTAMP where backfilled_at is null");
        // 다른 테스트가 남긴 회원은 건너뛴다
        doReturn(List.of())
                .when(badgeAwarder)
                .eligible(argThat(id -> id < RANGE_FROM || id > RANGE_TO));
        doReturn(new BigDecimal("600")).when(meals).totalProteinG(OVER);
        doReturn(new BigDecimal("499.99")).when(meals).totalProteinG(UNDER);
        doReturn(new BigDecimal("500")).when(meals).totalProteinG(ALSO_OVER);
    }

    @AfterEach
    void cleanRows() {
        // 남은 이벤트 전달이 정리 뒤에 행을 다시 만들지 않게 실행기가 빌 때까지 기다린다
        EventExecutorIdle.waitFor(eventExecutor);
        jdbc.update(
                "delete from meal_item where meal_id in (select id from meal where member_id"
                        + " between ? and ?)",
                RANGE_FROM,
                RANGE_TO);
        jdbc.update("delete from meal where member_id between ? and ?", RANGE_FROM, RANGE_TO);
        jdbc.update("delete from food where source_id = ?", FOOD_SOURCE_ID);
        jdbc.update(
                "delete from event_publication where handler_id = ? and payload like ?",
                "growth.badge-award-on-meal-recorded",
                "%" + MEAL_ONLY + "%");
        for (long member : List.of(OVER, UNDER, ALSO_OVER, MEAL_ONLY, NO_RECORD)) {
            CumulativeBadgePublications.deleteFor(jdbc, member);
        }
        FirstRecordBadgePublications.deleteFor(jdbc, MEAL_ONLY);
        FirstRecordBadgePublications.deleteFor(jdbc, NO_RECORD);
        jdbc.update(
                "delete from member_notification where member_id in (?, ?)", MEAL_ONLY, NO_RECORD);
        jdbc.update("delete from member where id in (?, ?)", MEAL_ONLY, NO_RECORD);
        jdbc.update(
                "delete from member_badge where member_id between ? and ?", RANGE_FROM, RANGE_TO);
        jdbc.update(
                "delete from member_badge where badge_id in (select id from badge where code in"
                        + " (?, ?))",
                PROTEIN_500,
                STREAK_ONLY);
        jdbc.update(
                "delete from growth_member_lock where member_id between ? and ?",
                RANGE_FROM,
                RANGE_TO);
        jdbc.update(
                "delete from growth_record where member_id between ? and ?", RANGE_FROM, RANGE_TO);
        jdbc.update("delete from badge where code in (?, ?)", PROTEIN_500, STREAK_ONLY);
    }

    // T23. 조건을 넘은 회원만 지급되고 알림이 한 번 나간다. 끝나면 정의가 확인함이 된다
    @Test
    void 빈_누적_단백질_정의는_조건을_넘은_회원에게만_지급하고_확인함으로_기록한다() {
        member(OVER);
        member(UNDER);
        definition(PROTEIN_500, "DIET", "PROTEIN_G", 500);

        BadgeBackfillService.Result result = backfill.run();

        assertThat(earnedRows(OVER, PROTEIN_500)).isEqualTo(1);
        assertThat(earnedRows(UNDER, PROTEIN_500)).isZero();
        assertThat(CumulativeBadgePublications.idsOf(jdbc, OVER, badgeId(PROTEIN_500))).hasSize(1);
        assertThat(CumulativeBadgePublications.idsOf(jdbc, UNDER, badgeId(PROTEIN_500))).isEmpty();
        assertThat(backfilledAt(PROTEIN_500)).isNotNull();
        assertThat(result.definitions()).isEqualTo(1);
        assertThat(result.failedMembers()).isZero();
        assertThat(result.marked()).isTrue();
    }

    // T24. 모든 정의가 확인함이면 회원을 확인하지 않는다
    @Test
    void 모든_정의가_확인함이면_회원을_확인하지_않는다() {
        member(OVER);
        definition(PROTEIN_500, "DIET", "PROTEIN_G", 500);
        jdbc.update(
                "update badge set backfilled_at = ? where code = ?",
                Timestamp.valueOf(LocalDateTime.of(2026, 11, 1, 9, 0)),
                PROTEIN_500);

        BadgeBackfillService.Result result = backfill.run();

        verify(badgeAwarder, never()).eligible(any());
        verify(badgeAwarder, never()).award(any(), any());
        verify(meals, never()).totalProteinG(anyLong());
        verify(workouts, never()).totalVolumeKg(any());
        assertThat(result.members()).isZero();
        assertThat(earnedRows(OVER, PROTEIN_500)).isZero();
        // 이미 채운 시각을 다시 쓰지 않는다
        assertThat(backfilledAt(PROTEIN_500)).isEqualTo(LocalDateTime.of(2026, 11, 1, 9, 0));
    }

    // T25. 한 회원이 실패하면 나머지는 지급하고 정의는 빈 채로 둔다. 다시 돌리면 실패했던 회원만 새로 받는다
    @Test
    void 한_회원이_실패하면_정의를_비워_두고_다시_돌리면_그_회원만_새로_지급한다() {
        member(OVER);
        member(UNDER);
        member(ALSO_OVER);
        definition(PROTEIN_500, "DIET", "PROTEIN_G", 500);
        doThrow(new IllegalStateException("지급 실패")).when(recorder).award(eq(OVER), any(), any());

        BadgeBackfillService.Result first = backfill.run();

        // 먼저 도는 회원이 실패해도 뒤의 회원은 지급된다
        assertThat(earnedRows(OVER, PROTEIN_500)).isZero();
        assertThat(earnedRows(ALSO_OVER, PROTEIN_500)).isEqualTo(1);
        assertThat(first.failedMembers()).isEqualTo(1);
        assertThat(first.marked()).isFalse();
        assertThat(backfilledAt(PROTEIN_500)).isNull();

        Mockito.reset(recorder);
        BadgeBackfillService.Result second = backfill.run();

        assertThat(earnedRows(OVER, PROTEIN_500)).isEqualTo(1);
        assertThat(earnedRows(ALSO_OVER, PROTEIN_500)).isEqualTo(1);
        assertThat(earnedRows(UNDER, PROTEIN_500)).isZero();
        // 두 번 돌았어도 회원마다 알림은 한 번이다
        assertThat(CumulativeBadgePublications.idsOf(jdbc, OVER, badgeId(PROTEIN_500))).hasSize(1);
        assertThat(CumulativeBadgePublications.idsOf(jdbc, ALSO_OVER, badgeId(PROTEIN_500)))
                .hasSize(1);
        assertThat(second.failedMembers()).isZero();
        assertThat(backfilledAt(PROTEIN_500)).isNotNull();
    }

    // T26. 연속 달성 정의만 비어 있으면 회원을 확인하지 않고 시각만 채운다
    @Test
    void 연속_달성_정의만_비어_있으면_회원을_확인하지_않고_확인함으로_기록한다() {
        member(OVER);
        definition(STREAK_ONLY, "T790_BF", "STREAK_DAYS", 3);

        BadgeBackfillService.Result result = backfill.run();

        verify(badgeAwarder, never()).eligible(any());
        verify(badgeAwarder, never()).award(any(), any());
        verify(meals, never()).totalProteinG(anyLong());
        verify(workouts, never()).totalVolumeKg(any());
        assertThat(result.definitions()).isEqualTo(1);
        assertThat(result.members()).isZero();
        assertThat(backfilledAt(STREAK_ONLY)).isNotNull();
        assertThat(earnedRows(OVER, STREAK_ONLY)).isZero();
    }

    // T28. 첫 기록 정의는 실제 기록이 있는 회원에게만 준다. 기록이 없는 회원은 아무것도 받지 않는다
    @Test
    void 빈_첫_기록_정의는_그_기록이_있는_회원에게만_지급한다() {
        // 기록 이벤트의 지급이 유실된 상황을 만든다. 저장은 실제로 하고, 핸들러의 지급만 막는다
        doNothing().when(recordAwardService).awardAfterRecord(anyLong(), anyString());
        firstRecordDefinition(DIET_FIRST, "첫 식사", "첫 식사를 기록했어요", "DIET");
        firstRecordDefinition(WORKOUT_FIRST, "첫 운동", "첫 운동을 완료하고 기록했어요", "WORKOUT");
        member(MEAL_ONLY);
        member(NO_RECORD);
        jdbc.update(
                "insert into member (id, status, role, created_at, updated_at)"
                        + " values (?, 'ACTIVE', 'USER', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),"
                        + " (?, 'ACTIVE', 'USER', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                MEAL_ONLY,
                NO_RECORD);
        saveMeal(MEAL_ONLY);
        EventExecutorIdle.waitFor(eventExecutor);
        assertThat(earnedCodes(MEAL_ONLY)).isEmpty();

        BadgeBackfillService.Result result = backfill.run();

        EventExecutorIdle.waitFor(eventExecutor);
        assertThat(earnedCodes(MEAL_ONLY)).containsExactly(DIET_FIRST);
        assertThat(earnedCodes(NO_RECORD)).isEmpty();
        assertThat(
                        jdbc.queryForList(
                                "select concat(member_id, '|', notification_key) from member_notification"
                                        + " where member_id in (?, ?)",
                                String.class,
                                MEAL_ONLY,
                                NO_RECORD))
                .containsExactly(MEAL_ONLY + "|BADGE:" + badgeId(DIET_FIRST));
        assertThat(FirstRecordBadgePublications.idsOf(jdbc, NO_RECORD)).isEmpty();
        assertThat(FirstRecordBadgePublications.idsOf(jdbc, MEAL_ONLY))
                .singleElement()
                .satisfies(
                        id ->
                                assertThat(
                                                jdbc.queryForObject(
                                                        "select processed_at from event_publication where id = ?",
                                                        Timestamp.class,
                                                        id))
                                        .isNotNull());
        assertThat(result.failedMembers()).isZero();
        assertThat(result.marked()).isTrue();
        assertThat(backfilledAt(DIET_FIRST)).isNotNull();
        assertThat(backfilledAt(WORKOUT_FIRST)).isNotNull();
    }

    // T27. 시작 실행은 지연을 준 @Scheduled이고 잠금 이름을 가진다. 이름의 유일성은 SchedulerLockRuleTest가 본다
    @Test
    void 시작_작업은_지연_실행이고_잠금_이름을_가진다() throws Exception {
        var method = BadgeBackfillScheduler.class.getMethod("onStartup");
        Scheduled scheduled = method.getAnnotation(Scheduled.class);
        SchedulerLock lock = method.getAnnotation(SchedulerLock.class);

        assertThat(scheduled).isNotNull();
        assertThat(scheduled.initialDelayString())
                .isEqualTo("${kkugi.growth.startup-delay-minutes:1}");
        assertThat(scheduled.initialDelay()).isEqualTo(-1);
        assertThat(scheduled.timeUnit()).isEqualTo(TimeUnit.MINUTES);
        assertThat(scheduled.cron()).isEmpty();
        assertThat(scheduled.fixedDelay()).isEqualTo(-1);
        assertThat(scheduled.fixedRate()).isEqualTo(-1);
        assertThat(lock).isNotNull();
        assertThat(lock.name()).isEqualTo("growthBadgeBackfill.startup");
    }

    // T29(리뷰 U3). 매일 실행은 한국 시간 04:50의 cron이고 시작 실행과 다른 잠금 이름을 가진다.
    // 두 실행 모두 잠금을 최대 30분 쥔다. 이름의 유일성은 SchedulerLockRuleTest가 본다
    @Test
    void 매일_작업은_새벽_4시_50분에_돌고_두_실행_모두_잠금을_30분까지_쥔다() throws Exception {
        var daily = BadgeBackfillScheduler.class.getMethod("daily");
        Scheduled scheduled = daily.getAnnotation(Scheduled.class);
        SchedulerLock dailyLock = daily.getAnnotation(SchedulerLock.class);
        SchedulerLock startupLock =
                BadgeBackfillScheduler.class
                        .getMethod("onStartup")
                        .getAnnotation(SchedulerLock.class);

        assertThat(scheduled).isNotNull();
        assertThat(scheduled.cron()).isEqualTo("0 50 4 * * *");
        assertThat(scheduled.zone()).isEqualTo("Asia/Seoul");
        assertThat(scheduled.initialDelayString()).isEmpty();
        assertThat(scheduled.initialDelay()).isEqualTo(-1);
        assertThat(scheduled.fixedDelay()).isEqualTo(-1);
        assertThat(scheduled.fixedRate()).isEqualTo(-1);
        assertThat(dailyLock).isNotNull();
        assertThat(dailyLock.name()).isEqualTo("growthBadgeBackfill");
        assertThat(Duration.parse(dailyLock.lockAtMostFor())).isEqualTo(Duration.ofMinutes(30));
        assertThat(startupLock).isNotNull();
        assertThat(Duration.parse(startupLock.lockAtMostFor())).isEqualTo(Duration.ofMinutes(30));
    }

    /** 성장 기록만 있는 회원을 만든다 */
    private void member(long memberId) {
        jdbc.update(
                "insert into growth_record (member_id, started_on, diet_streak_days,"
                        + " diet_longest_days, workout_streak_weeks, workout_longest_weeks, version,"
                        + " created_at, updated_at) values (?, DATE '2026-10-01', 0, 0, 0, 0, 0,"
                        + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                memberId);
    }

    /** 아직 확인하지 않은 정의를 만든다 */
    private void definition(String code, String category, String kind, int threshold) {
        jdbc.update(
                "insert into badge (code, name, description, category, condition_kind, threshold,"
                        + " created_at, updated_at) values (?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP,"
                        + " CURRENT_TIMESTAMP)",
                code,
                code,
                code,
                category,
                kind,
                threshold);
    }

    /**
     * 실제 첫 기록 정의를 아직 확인하지 않은 상태로 둔다. 다른 테스트가 이미 만들었으면 그 줄을 쓰고, 끝나도 지우지 않는다. 다른 테스트도 같은 코드를 만들어 두고
     * 쓰기 때문이다. 남는 줄이므로 이름과 설명을 시드와 같게 넣는다. 다르게 넣으면 그 이름을 읽는 다른 테스트가 순서에 따라 실패한다.
     */
    private void firstRecordDefinition(
            String code, String name, String description, String category) {
        jdbc.update(
                "insert into badge (code, name, description, category, condition_kind, threshold,"
                        + " created_at, updated_at) select ?, ?, ?, ?, 'FIRST_RECORD', 1,"
                        + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP where not exists (select 1 from"
                        + " badge where code = ?)",
                code,
                name,
                description,
                category,
                code);
        jdbc.update("update badge set backfilled_at = null where code = ?", code);
    }

    /** Meal의 저장 유스케이스로 오늘 식사 하나를 실제로 저장한다 */
    private void saveMeal(long memberId) {
        long foodId =
                foods.save(
                                new Food(
                                        FOOD_SOURCE_ID,
                                        "닭가슴살",
                                        new NutritionPer100g(
                                                new BigDecimal("110"),
                                                new BigDecimal("0"),
                                                new BigDecimal("25"),
                                                new BigDecimal("1")),
                                        100,
                                        true))
                        .getId();
        mealCommands.save(
                new MealSaveCommand(
                        memberId,
                        UUID.randomUUID().toString(),
                        1,
                        OffsetDateTime.now(ZoneId.of("Asia/Seoul")),
                        MealType.LUNCH,
                        List.of(new MealItemCommand(foodId, 100, null))));
    }

    private List<String> earnedCodes(long memberId) {
        return jdbc.queryForList(
                "select b.code from member_badge mb join badge b on b.id = mb.badge_id"
                        + " where mb.member_id = ? order by b.code",
                String.class,
                memberId);
    }

    private long badgeId(String code) {
        return jdbc.queryForObject("select id from badge where code = ?", Long.class, code);
    }

    private LocalDateTime backfilledAt(String code) {
        List<Timestamp> rows =
                jdbc.query(
                        "select backfilled_at from badge where code = ?",
                        (rs, n) -> rs.getTimestamp(1),
                        code);
        assertThat(rows).hasSize(1);
        return rows.getFirst() == null ? null : rows.getFirst().toLocalDateTime();
    }

    private int earnedRows(long memberId, String code) {
        return jdbc.queryForObject(
                "select count(*) from member_badge mb join badge b on b.id = mb.badge_id"
                        + " where mb.member_id = ? and b.code = ?",
                Integer.class,
                memberId,
                code);
    }
}
