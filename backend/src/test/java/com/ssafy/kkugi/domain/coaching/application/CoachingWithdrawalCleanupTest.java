package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.coaching.model.ActivityLevel;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.DailyGoal;
import com.ssafy.kkugi.domain.coaching.model.DailyGoalRepository;
import com.ssafy.kkugi.domain.coaching.model.Gender;
import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.domain.coaching.model.LastMealBasis;
import com.ssafy.kkugi.domain.coaching.model.LastMealRecommendation;
import com.ssafy.kkugi.domain.coaching.model.LastMealRecommendationRepository;
import com.ssafy.kkugi.domain.coaching.model.MacroRatio;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.coaching.model.TargetCalculator;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoal;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoalCount;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoalRepository;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutJudgment;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutJudgmentRepository;
import com.ssafy.kkugi.domain.coaching.model.WeightKg;
import com.ssafy.kkugi.domain.coaching.model.WeightRecord;
import com.ssafy.kkugi.domain.coaching.model.WeightRecordRepository;
import com.ssafy.kkugi.domain.member.event.MemberWithdrawn;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

// 플랜 S15P31E101-290 T6·T7. 탈퇴 처리(핸들러)가 끝난 뒤 늦게 커밋된 Coaching 행이 정리 작업 한 번으로 지워지는지 실제 H2와 실제 커밋으로
// 확인한다.
// 회원 행은 Member 코드를 거치지 않고 SQL로 만든다. 만든 행은 끝나고 지운다.
@SpringBootTest
class CoachingWithdrawalCleanupTest {

    /** 정리 창 안에 탈퇴한 회원 */
    private static final long A = 970_291L;

    /** 탈퇴하지 않은 회원 */
    private static final long B = 970_292L;

    /** 정리 창(7일) 밖에 탈퇴한 회원 */
    private static final long C = 970_293L;

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final List<String> TABLES =
            List.of(
                    "program",
                    "daily_goal",
                    "weight_record",
                    "weekly_workout_goal",
                    "weekly_workout_judgment",
                    "last_meal_recommendation");
    private static final LocalDate DAY = LocalDate.of(2026, 10, 20);
    private static final LocalDate WEEK = LocalDate.of(2026, 10, 19);

    @Autowired private CoachingWithdrawalCleanupScheduler cleanup;
    @Autowired private CoachingMemberEraser eraser;
    @Autowired private ApplicationEventPublisher eventPublisher;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private LastMealRecommendationRepository lastMealRecommendationRepository;
    @Autowired private CoachingPlanRepository planRepository;
    @Autowired private DailyGoalRepository dailyGoalRepository;
    @Autowired private WeightRecordRepository weightRecordRepository;
    @Autowired private WeeklyWorkoutGoalRepository weeklyWorkoutGoalRepository;
    @Autowired private WeeklyWorkoutJudgmentRepository weeklyWorkoutJudgmentRepository;

    @BeforeEach
    void seedMembers() {
        LocalDateTime now = LocalDateTime.now(SEOUL);
        insertMember(A, "DEACTIVATED", now.minusHours(1));
        insertMember(B, "ACTIVE", null);
        insertMember(C, "DEACTIVATED", now.minusDays(8));
    }

    @AfterEach
    void cleanUp() {
        eraser.erase(A);
        eraser.erase(B);
        eraser.erase(C);
        jdbc.update("delete from member where id in (?, ?, ?)", A, B, C);
    }

    // T6
    @Test
    void 핸들러_뒤에_생긴_탈퇴_회원_행을_한번에_정리한다() {
        // 탈퇴가 커밋되고 핸들러가 정리를 마친 뒤에, 탈퇴 전에 시작한 쓰기가 늦게 커밋된다
        transactionTemplate.executeWithoutResult(
                status -> eventPublisher.publishEvent(new MemberWithdrawn(A)));
        seed(A);
        seed(C);
        assertThat(rowCounts(A)).allSatisfy((table, count) -> assertThat(count).isOne());

        cleanup.daily();

        assertThat(rowCounts(A)).allSatisfy((table, count) -> assertThat(count).isZero());
        // 정리 창 밖의 탈퇴 회원은 건드리지 않는다
        assertThat(rowCounts(C)).allSatisfy((table, count) -> assertThat(count).isOne());
    }

    // T7
    @Test
    void 탈퇴하지_않은_회원의_데이터는_그대로다() {
        seed(A);
        seed(B);
        Map<String, Integer> before = rowCounts(B);

        cleanup.daily();

        assertThat(rowCounts(B))
                .isEqualTo(before)
                .allSatisfy((table, count) -> assertThat(count).isOne());
        assertThat(dailyGoalRepository.findByMemberIdAndGoalDate(B, DAY))
                .hasValueSatisfying(goal -> assertThat(goal.isJudged()).isTrue());
        assertThat(rowCounts(A)).allSatisfy((table, count) -> assertThat(count).isZero());
    }

    private void insertMember(long id, String status, LocalDateTime deactivatedAt) {
        LocalDateTime now = LocalDateTime.now(SEOUL);
        jdbc.update(
                "insert into member (id, status, role, deactivated_at, created_at, updated_at)"
                        + " values (?, ?, 'USER', ?, ?, ?)",
                id,
                status,
                deactivatedAt,
                now,
                now);
    }

    /** 각 대상 테이블에 그 회원의 행을 하나씩 만든다. 하루 목표는 판정까지 해 둔다. */
    /** 회원별 추천 ID. 항목 테이블에는 member_id가 없어 부모 ID로 센다(S15P31E101-583 리뷰 U8). */
    private final Map<Long, Long> recommendationIds = new java.util.HashMap<>();

    private void seed(long memberId) {
        var recommendation =
                lastMealRecommendationRepository.saveAndFlush(
                        LastMealRecommendation.goalMet(
                                memberId,
                                DAY,
                                new LastMealBasis(
                                        new BigDecimal("2000"),
                                        new MacroRatio(
                                                new BigDecimal("40"),
                                                new BigDecimal("30"),
                                                new BigDecimal("30")),
                                        1800,
                                        new BigDecimal("185"),
                                        new BigDecimal("100"),
                                        new BigDecimal("45"))));
        recommendationIds.put(memberId, recommendation.getId());
        jdbc.update(
                "insert into last_meal_recommendation_item (recommendation_id, refresh_no, seq,"
                        + " food_id, food_name, grams, kcal_per_100g, carb_per_100g,"
                        + " protein_per_100g, fat_per_100g, created_at)"
                        + " values (?, 0, 1, 10, '음식', 100, 100, 10, 10, 1, ?)",
                recommendation.getId(),
                LocalDateTime.of(2026, 10, 20, 17, 0));
        CoachingPlan plan =
                planRepository.saveAndFlush(
                        CoachingPlan.byFormula(
                                memberId,
                                new PlanInput(
                                        Gender.FEMALE,
                                        LocalDate.of(1996, 3, 1),
                                        new BigDecimal("160"),
                                        new BigDecimal("60"),
                                        HealthGoal.LOSE,
                                        ActivityLevel.MODERATE),
                                new TargetCalculator(),
                                DAY));
        DailyGoal goal = DailyGoal.of(plan, DAY, DAY.plusDays(1));
        goal.judge(plan.getTargetKcal().intValue(), LocalDateTime.of(2026, 10, 21, 0, 0));
        dailyGoalRepository.saveAndFlush(goal);
        weightRecordRepository.saveAndFlush(
                WeightRecord.record(memberId, DAY, WeightKg.of(new BigDecimal("60.0")), DAY));
        weeklyWorkoutGoalRepository.saveAndFlush(
                WeeklyWorkoutGoal.from(memberId, WEEK, WeeklyWorkoutGoalCount.of(3)));
        weeklyWorkoutJudgmentRepository.saveAndFlush(
                WeeklyWorkoutJudgment.of(
                        memberId, WEEK.minusWeeks(1), 3, 3, LocalDateTime.of(2026, 10, 19, 0, 1)));
    }

    private Map<String, Integer> rowCounts(long memberId) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String table : TABLES) {
            counts.put(
                    table,
                    jdbc.queryForObject(
                            "select count(*) from " + table + " where member_id = ?",
                            Integer.class,
                            memberId));
        }
        counts.put(
                "last_meal_recommendation_item",
                jdbc.queryForObject(
                        "select count(*) from last_meal_recommendation_item where recommendation_id = ?",
                        Integer.class,
                        recommendationIds.get(memberId)));
        return counts;
    }
}
