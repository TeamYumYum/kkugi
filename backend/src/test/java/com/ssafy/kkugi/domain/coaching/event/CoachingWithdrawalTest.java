package com.ssafy.kkugi.domain.coaching.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.ssafy.kkugi.domain.coaching.application.CoachingMemberEraser;
import com.ssafy.kkugi.domain.coaching.application.DailyGoalService;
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
import com.ssafy.kkugi.domain.coaching.model.PlanAdjustment;
import com.ssafy.kkugi.domain.coaching.model.PlanAdjustmentOutcome;
import com.ssafy.kkugi.domain.coaching.model.PlanAdjustmentRepository;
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
import com.ssafy.kkugi.domain.member.application.MemberOnboardingService;
import com.ssafy.kkugi.domain.member.application.MemberRegistrar;
import com.ssafy.kkugi.domain.member.application.MemberWithdrawer;
import com.ssafy.kkugi.domain.member.application.ProfileCommand;
import com.ssafy.kkugi.domain.member.application.SocialIdentity;
import com.ssafy.kkugi.domain.member.event.MemberWithdrawn;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import com.ssafy.kkugi.global.event.GrowthStartPublications;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.transaction.support.TransactionTemplate;

// S15P31E101-285 플랜 T1~T6, S15P31E101-474 T18. 탈퇴 커밋 뒤 추천을 포함한 Coaching 행 삭제를 실제 H2와 커밋으로 확인한다.
// 테스트를 트랜잭션으로 감싸지 않는다. 이벤트는 TransactionTemplate 안에서 발행해 커밋 뒤에 핸들러가 받게 한다. 만든 행은 끝나고 지운다.
@SpringBootTest
class CoachingWithdrawalTest {

    private static final long A = 970_001L;
    private static final long B = 970_002L;
    private static final List<String> TABLES =
            List.of(
                    "program",
                    "daily_goal",
                    "weight_record",
                    "weekly_workout_goal",
                    "weekly_workout_judgment",
                    "last_meal_recommendation",
                    "plan_adjustment");
    private static final LocalDate DAY = LocalDate.of(2026, 10, 20);
    private static final LocalDate WEEK = LocalDate.of(2026, 10, 19);

    /** 앞 스레드가 하루 목표 잠금을 쥐고 머무는 시간. H2의 잠금 대기 한도보다 넉넉히 짧게 둔다. */
    private static final long HOLD_MILLIS = 400;

    @Autowired private ApplicationEventPublisher eventPublisher;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private CoachingMemberEraser eraser;
    @Autowired private DailyGoalService dailyGoalService;
    @Autowired private LastMealRecommendationRepository lastMealRecommendationRepository;
    @Autowired private CoachingPlanRepository planRepository;
    @Autowired private DailyGoalRepository dailyGoalRepository;
    @Autowired private WeightRecordRepository weightRecordRepository;
    @Autowired private WeeklyWorkoutGoalRepository weeklyWorkoutGoalRepository;
    @Autowired private WeeklyWorkoutJudgmentRepository weeklyWorkoutJudgmentRepository;
    @Autowired private PlanAdjustmentRepository planAdjustmentRepository;
    @Autowired private MemberRegistrar memberRegistrar;
    @Autowired private MemberOnboardingService memberOnboardingService;
    @Autowired private MemberWithdrawer memberWithdrawer;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;

    private Long realMember;

    @AfterEach
    void cleanUp() {
        eraser.erase(A);
        eraser.erase(B);
        if (realMember != null) {
            GrowthStartPublications.deleteAfterIdle(jdbcTemplate, eventExecutor, realMember);
            eraser.erase(realMember);
        }
    }

    @Test
    void 탈퇴_이벤트_뒤_그_회원의_코칭_행이_모두_지워진다() {
        seed(A);

        withdraw(A);

        assertThat(rowCounts(A)).allSatisfy((table, count) -> assertThat(count).isZero());
    }

    @Test
    void 다른_회원의_코칭_행은_그대로다() {
        seed(A);
        seed(B);
        Map<String, Integer> before = rowCounts(B);

        withdraw(A);

        assertThat(rowCounts(B))
                .isEqualTo(before)
                .allSatisfy((table, count) -> assertThat(count).isOne());
        assertThat(dailyGoalRepository.findByMemberIdAndGoalDate(B, DAY))
                .hasValueSatisfying(goal -> assertThat(goal.isJudged()).isTrue());
    }

    @Test
    void 같은_이벤트를_두번_받아도_실패하지_않는다() {
        seed(A);
        seed(B);

        withdraw(A);
        assertThatCode(() -> withdraw(A)).doesNotThrowAnyException();

        assertThat(rowCounts(A)).allSatisfy((table, count) -> assertThat(count).isZero());
        assertThat(rowCounts(B)).allSatisfy((table, count) -> assertThat(count).isOne());
    }

    @Test
    void 탈퇴가_롤백되면_지우지_않는다() {
        seed(A);

        transactionTemplate.executeWithoutResult(
                status -> {
                    eventPublisher.publishEvent(new MemberWithdrawn(A));
                    status.setRollbackOnly();
                });

        assertThat(rowCounts(A)).allSatisfy((table, count) -> assertThat(count).isOne());
    }

    @Test
    void 하루_목표_판정이_행을_잠근_동안_삭제는_기다렸다가_지운다() throws Exception {
        seed(A);
        Long goalId = dailyGoalRepository.findByMemberIdAndGoalDate(A, DAY).orElseThrow().getId();
        CountDownLatch locked = new CountDownLatch(1);
        Thread judge =
                new Thread(
                        () ->
                                transactionTemplate.executeWithoutResult(
                                        status -> {
                                            dailyGoalRepository
                                                    .findForJudgmentById(goalId)
                                                    .orElseThrow();
                                            locked.countDown();
                                            sleep(HOLD_MILLIS);
                                        }));
        judge.start();
        assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();

        long startedAt = System.nanoTime();
        eraser.erase(A);
        long waitedMillis = (System.nanoTime() - startedAt) / 1_000_000;
        judge.join();

        assertThat(waitedMillis).isGreaterThanOrEqualTo(HOLD_MILLIS / 2);
        assertThat(rowCounts(A)).allSatisfy((table, count) -> assertThat(count).isZero());
    }

    // 실제 Member 탈퇴가 낸 이벤트로 지운 뒤, 탈퇴 회원의 프로필 조회가 비어 있어 하루 목표 조회가 계획을 다시 만들지 않는다(D6)
    @Test
    void 탈퇴_뒤_하루_목표_조회는_계획을_다시_만들지_않는다() {
        String providerUserId = "coaching-withdrawal-" + UUID.randomUUID();
        realMember =
                memberRegistrar
                        .register(
                                new SocialIdentity(
                                        SocialProvider.EMAIL_DEV, providerUserId, providerUserId))
                        .getId();
        memberOnboardingService.completeOnboarding(
                realMember,
                new ProfileCommand(
                        "꾸기친구",
                        com.ssafy.kkugi.domain.member.model.HealthGoal.LOSE,
                        com.ssafy.kkugi.domain.member.model.Gender.FEMALE,
                        LocalDate.of(1996, 3, 1),
                        new BigDecimal("160.0"),
                        new BigDecimal("70.0"),
                        com.ssafy.kkugi.domain.member.model.ActivityLevel.MODERATE));
        EventExecutorIdle.waitFor(eventExecutor);
        assertThat(planRepository.findByMemberIdAndEndedOnIsNull(realMember)).isPresent();

        memberWithdrawer.withdraw(realMember);

        assertThat(rowCounts(realMember)).allSatisfy((table, count) -> assertThat(count).isZero());
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
        assertThat(dailyGoalService.find(realMember, today)).isEmpty();
        assertThat(rowCounts(realMember)).allSatisfy((table, count) -> assertThat(count).isZero());
    }

    private void withdraw(long memberId) {
        transactionTemplate.executeWithoutResult(
                status -> eventPublisher.publishEvent(new MemberWithdrawn(memberId)));
    }

    /** 각 대상 테이블에 그 회원의 행을 하나씩 만든다. 하루 목표는 판정까지 해 둔다. */
    private void seed(long memberId) {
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
        planAdjustmentRepository.saveAndFlush(
                PlanAdjustment.of(
                        memberId, WEEK, PlanAdjustmentOutcome.HELD, "NOT_ENOUGH_RECORDS", null));
    }

    private Map<String, Integer> rowCounts(long memberId) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String table : TABLES) {
            counts.put(
                    table,
                    jdbcTemplate.queryForObject(
                            "select count(*) from " + table + " where member_id = ?",
                            Integer.class,
                            memberId));
        }
        return counts;
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
