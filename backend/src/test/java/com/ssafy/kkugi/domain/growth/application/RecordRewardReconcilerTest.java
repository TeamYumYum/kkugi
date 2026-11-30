package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import com.ssafy.kkugi.domain.meal.application.MealCommandService;
import com.ssafy.kkugi.domain.meal.application.MealItemCommand;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.domain.meal.application.MealSaveCommand;
import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import com.ssafy.kkugi.global.event.CumulativeBadgePublications;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import com.ssafy.kkugi.global.event.FirstRecordBadgePublications;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * S15P31E101-804 보상 대사. 정상 경로(발행 기록 → 지급 → 알림)가 빠뜨린 결과를 지금 DB 상태로 다시 맞추고, 두 번 돌려도 더 주지 않는다. 빠진 상태는
 * 정상 경로가 끝난 뒤 행을 지워 만든다. 서버가 같은 발행 기록 전달 도중 다섯 번 꺼져 줄이 멈춘 것과 결과가 같다.
 */
@SpringBootTest
class RecordRewardReconcilerTest {

    private static final long MEMBER = 600_701L;
    private static final long OTHER = 600_702L;
    private static final String PROTEIN = "DIET_PROTEIN_T06R";
    private static final String DIET_FIRST = "DIET_FIRST_RECORD";
    private static final String FOOD_SOURCE_ID = "T06R-CHICKEN";

    @Autowired private RecordRewardReconciler reconciler;
    @Autowired private MealCommandService mealCommands;
    @Autowired private FoodRepository foods;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @MockitoSpyBean private MealQueryService meals;

    private LocalDateTime from;
    private LocalDateTime to;

    @BeforeEach
    void prepare() {
        clean();
        // 같은 H2를 쓰는 다른 테스트의 식사는 보지 않는다
        doAnswer(
                        invocation -> {
                            @SuppressWarnings("unchecked")
                            List<Long> all = (List<Long>) invocation.callRealMethod();
                            return all.stream().filter(id -> id == MEMBER || id == OTHER).toList();
                        })
                .when(meals)
                .memberIdsRecordedBetween(any(), any());
        // 첫 식사 뱃지는 공용 시드에 없다. 다른 테스트처럼 없을 때만 넣고 지우지 않는다
        jdbc.update(
                "insert into badge (code, name, description, category, condition_kind, threshold,"
                        + " created_at, updated_at)"
                        + " select 'DIET_FIRST_RECORD', '첫 식사', '첫 식사를 기록했어요', 'DIET',"
                        + " 'FIRST_RECORD', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP"
                        + " where not exists (select 1 from badge where code ="
                        + " 'DIET_FIRST_RECORD')");
        jdbc.update(
                "insert into badge (code, name, description, category, condition_kind, threshold,"
                        + " created_at, updated_at) values (?, '단백질 대사 시험', '단백질 대사 시험', 'DIET',"
                        + " 'PROTEIN_G', 20, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                PROTEIN);
        for (long member : List.of(MEMBER, OTHER)) {
            jdbc.update(
                    "insert into member (id, status, role, created_at, updated_at)"
                            + " values (?, 'ACTIVE', 'USER', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                    member);
        }
        LocalDateTime now = LocalDateTime.now(ZoneId.of("Asia/Seoul"));
        from = now.minusDays(1);
        to = now.plusDays(1);
    }

    @AfterEach
    void clean() {
        EventExecutorIdle.waitFor(eventExecutor);
        for (long member : List.of(MEMBER, OTHER)) {
            CumulativeBadgePublications.deleteFor(jdbc, member);
            FirstRecordBadgePublications.deleteFor(jdbc, member);
            jdbc.update(
                    "delete from event_publication where handler_id like 'growth.badge-award-on-%'"
                            + " and payload like ?",
                    "%" + member + "%");
            jdbc.update("delete from member_notification where member_id = ?", member);
            jdbc.update("delete from member_badge where member_id = ?", member);
            jdbc.update("delete from growth_member_lock where member_id = ?", member);
            jdbc.update(
                    "delete from meal_item where meal_id in (select id from meal where member_id = ?)",
                    member);
            jdbc.update("delete from meal where member_id = ?", member);
            jdbc.update("delete from member where id = ?", member);
        }
        jdbc.update("delete from food where source_id = ?", FOOD_SOURCE_ID);
        jdbc.update("delete from badge where code = ?", PROTEIN);
    }

    @Test
    void 빠진_지급과_알림을_채우고_두_번_돌려도_더_주지_않는다() {
        long food = chicken();
        saveMeal(MEMBER, food);
        saveMeal(OTHER, food);
        EventExecutorIdle.waitFor(eventExecutor);
        assertThat(earned(MEMBER)).containsExactlyInAnyOrder(DIET_FIRST, PROTEIN);
        assertThat(notified(MEMBER)).isEqualTo(2);

        // MEMBER는 지급과 알림이 모두 빠졌고, OTHER는 누적 뱃지 알림만 빠졌다
        jdbc.update("delete from member_notification where member_id = ?", MEMBER);
        jdbc.update("delete from member_badge where member_id = ?", MEMBER);
        jdbc.update(
                "delete from member_notification where member_id = ? and notification_key = ?",
                OTHER,
                "BADGE:" + badgeId(PROTEIN));

        RecordRewardReconciler.Result first = reconciler.reconcile(from, to);
        EventExecutorIdle.waitFor(eventExecutor);

        assertThat(first.members()).isEqualTo(2);
        assertThat(first.missingGrants()).isEqualTo(2);
        assertThat(first.repairedGrants()).isEqualTo(2);
        assertThat(first.missingNotifications()).isEqualTo(1);
        assertThat(first.failedMembers()).isZero();
        assertThat(earned(MEMBER)).containsExactlyInAnyOrder(DIET_FIRST, PROTEIN);
        assertThat(earned(OTHER)).containsExactlyInAnyOrder(DIET_FIRST, PROTEIN);
        // 다시 지급한 뱃지의 알림은 지급 트랜잭션의 발행 기록이 남긴다
        assertThat(notified(MEMBER)).isEqualTo(2);
        assertThat(notified(OTHER)).isEqualTo(2);

        RecordRewardReconciler.Result second = reconciler.reconcile(from, to);

        assertThat(second.missingGrants()).isZero();
        assertThat(second.repairedGrants()).isZero();
        assertThat(second.missingNotifications()).isZero();
        assertThat(rows("member_badge", MEMBER)).isEqualTo(2);
        assertThat(rows("member_notification", MEMBER)).isEqualTo(2);
    }

    @Test
    void 범위_밖에_저장한_식사는_보지_않는다() {
        saveMeal(MEMBER, chicken());
        EventExecutorIdle.waitFor(eventExecutor);
        jdbc.update("delete from member_badge where member_id = ?", MEMBER);

        RecordRewardReconciler.Result result = reconciler.reconcile(to.plusDays(1), to.plusDays(2));

        assertThat(result.members()).isZero();
        assertThat(rows("member_badge", MEMBER)).isZero();
    }

    private long chicken() {
        return foods.save(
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
    }

    private void saveMeal(long memberId, long foodId) {
        mealCommands.save(
                new MealSaveCommand(
                        memberId,
                        UUID.randomUUID().toString(),
                        1,
                        OffsetDateTime.now(ZoneId.of("Asia/Seoul")),
                        MealType.LUNCH,
                        List.of(new MealItemCommand(foodId, 100, null))));
    }

    private List<String> earned(long memberId) {
        return jdbc.queryForList(
                "select b.code from member_badge mb join badge b on b.id = mb.badge_id"
                        + " where mb.member_id = ?",
                String.class,
                memberId);
    }

    private int notified(long memberId) {
        return rows("member_notification", memberId);
    }

    private int rows(String table, long memberId) {
        return jdbc.queryForObject(
                "select count(*) from " + table + " where member_id = ?", Integer.class, memberId);
    }

    private long badgeId(String code) {
        return jdbc.queryForObject("select id from badge where code = ?", Long.class, code);
    }
}
