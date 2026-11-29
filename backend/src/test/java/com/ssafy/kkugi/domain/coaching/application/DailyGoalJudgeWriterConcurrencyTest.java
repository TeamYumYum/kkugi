package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.coaching.event.DailyGoalJudged;
import com.ssafy.kkugi.domain.coaching.model.ActivityLevel;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.DailyGoal;
import com.ssafy.kkugi.domain.coaching.model.DailyGoalRepository;
import com.ssafy.kkugi.domain.coaching.model.Gender;
import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.coaching.model.TargetCalculator;
import com.ssafy.kkugi.domain.growth.model.DailyJudgmentRepository;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

// 리뷰 R1 F1·R2 F1. 서버 시작 때 판정과 자정 판정이 겹쳐 같은 하루 목표를 동시에 판정해도 한 번만 판정되고 이벤트도 한 번만 나간다.
// 앞쪽 판정이 커밋 전에 머무는 동안 뒤쪽 판정을 시작한다. 뒤쪽은 행 잠금에서 기다렸다가 이미 판정된 목표를 읽어야 한다.
// 테스트를 트랜잭션으로 감싸지 않아 커밋 뒤 이벤트가 전달된다. 만든 행은 끝나고 지운다.
@SpringBootTest
class DailyGoalJudgeWriterConcurrencyTest {

    private static final long MEMBER = 950_001L;
    private static final String HANDLER = "growth.streak-on-daily-goal-judged";
    private static final List<DailyGoalJudged> COMMITTED = new CopyOnWriteArrayList<>();

    @TestConfiguration
    static class CommittedEvents {
        @Bean
        Object committedJudgedEvents() {
            return new Object() {
                @TransactionalEventListener
                public void on(DailyGoalJudged event) {
                    COMMITTED.add(event);
                }
            };
        }
    }

    @Autowired private DailyGoalJudgeWriter writer;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @Autowired private CoachingPlanRepository planRepository;
    @Autowired private DailyGoalRepository goalRepository;
    @Autowired private DailyJudgmentRepository dailyJudgmentRepository;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private JdbcTemplate jdbc;

    private LocalDate day;

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from event_publication where handler_id = ?", HANDLER);
        dailyJudgmentRepository
                .findAllByMemberIdOrderByGoalDateAsc(MEMBER)
                .forEach(dailyJudgmentRepository::delete);
        goalRepository.findByMemberIdAndGoalDate(MEMBER, day).ifPresent(goalRepository::delete);
        planRepository.findByMemberIdAndEndedOnIsNull(MEMBER).ifPresent(planRepository::delete);
    }

    @Test
    void overlappingJudgmentsJudgeOnce() throws Exception {
        day = LocalDate.of(2026, 10, 21);
        // 다른 테스트가 남긴 같은 핸들러의 기록을 먼저 지워 이 판정의 기록만 센다
        jdbc.update("delete from event_publication where handler_id = ?", HANDLER);
        CoachingPlan plan =
                planRepository.saveAndFlush(
                        CoachingPlan.byFormula(
                                MEMBER,
                                new PlanInput(
                                        Gender.FEMALE,
                                        LocalDate.of(1996, 3, 1),
                                        new BigDecimal("160"),
                                        new BigDecimal("60"),
                                        HealthGoal.LOSE,
                                        ActivityLevel.MODERATE),
                                new TargetCalculator(),
                                day));
        DailyGoal goal = goalRepository.saveAndFlush(DailyGoal.of(plan, day, day.plusDays(1)));
        int onTarget = plan.getTargetKcal().intValue();
        CountDownLatch firstJudged = new CountDownLatch(1);

        Thread first =
                new Thread(
                        () ->
                                transactionTemplate.executeWithoutResult(
                                        status -> {
                                            writer.judge(
                                                    goal.getId(),
                                                    onTarget,
                                                    LocalDateTime.of(2026, 10, 22, 0, 0));
                                            firstJudged.countDown();
                                            sleep(300);
                                        }));
        first.start();
        assertThat(firstJudged.await(10, TimeUnit.SECONDS)).isTrue();
        // 앞쪽이 아직 커밋하지 않은 동안 섭취 0으로 다시 판정한다
        writer.judge(goal.getId(), 0, LocalDateTime.of(2026, 10, 22, 0, 1));
        first.join();
        EventExecutorIdle.waitFor(eventExecutor);

        DailyGoal after = goalRepository.findById(goal.getId()).orElseThrow();
        assertThat(after.getAchieved()).isTrue();
        assertThat(after.getIntakeKcal()).isEqualTo(onTarget);
        assertThat(COMMITTED.stream().filter(event -> event.memberId() == MEMBER).toList())
                .containsExactly(new DailyGoalJudged(MEMBER, day, true));
        // 발행 기록도 한 줄이고, 전달이 끝나 처리됨이다(S15P31E101-814)
        assertThat(
                        jdbc.queryForList(
                                "select processed_at from event_publication where handler_id = ?",
                                LocalDateTime.class,
                                HANDLER))
                .singleElement()
                .isNotNull();
        assertThat(dailyJudgmentRepository.findAllByMemberIdOrderByGoalDateAsc(MEMBER))
                .singleElement()
                .satisfies(judgment -> assertThat(judgment.isAchieved()).isTrue());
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
