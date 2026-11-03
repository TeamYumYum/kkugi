package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.coaching.model.ActivityLevel;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.Gender;
import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.coaching.model.TargetCalculator;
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
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

// 플랜 S15P31E101-460 T12·T14·T22·T23. 저장소(H2, 엔티티 스키마), 동시 생성, 알림 표시, 탈퇴 삭제를 실제 트랜잭션으로 본다.
@SpringBootTest
class WeeklyReportPersistenceTest {

    private static final long A = 94_601L;
    private static final long B = 94_602L;
    private static final LocalDate LAST_WEEK =
            LocalDate.now(ZoneId.of("Asia/Seoul"))
                    .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    .minusWeeks(1);
    private static final PlanInput INPUT =
            new PlanInput(
                    Gender.FEMALE,
                    LocalDate.of(1996, 3, 1),
                    new BigDecimal("160"),
                    new BigDecimal("60"),
                    HealthGoal.LOSE,
                    ActivityLevel.MODERATE);

    @Autowired private WeeklyReportRepository reports;
    @Autowired private CoachingPlanRepository plans;
    @Autowired private WeeklyReportService service;
    @Autowired private WeeklyReportNotificationService notifications;
    @Autowired private CoachingMemberEraser eraser;
    @MockitoBean private WeeklyReportNotifier notifier;
    @MockitoBean private WeeklyReportCommentWriter commentWriter;

    @AfterEach
    void cleanUp() {
        eraser.erase(A);
        eraser.erase(B);
    }

    // T23
    @Test
    void 같은_회원_주는_두_번_저장되지_않고_내용은_JSON으로_돌아온다() {
        reports.saveAndFlush(report(A, LAST_WEEK));

        WeeklyReport found = reports.findByMemberIdAndWeekStartDate(A, LAST_WEEK).orElseThrow();
        assertThat(found.getContent()).isEqualTo(content());
        assertThat(found.getUpdatedAt()).isNotNull();
        assertThatThrownBy(() -> reports.saveAndFlush(report(A, LAST_WEEK)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // T12
    @Test
    void 같은_회원_주를_동시에_만들어도_한_행이고_예외가_없다() throws Exception {
        plans.saveAndFlush(
                CoachingPlan.byFormula(A, INPUT, new TargetCalculator(), LAST_WEEK.minusWeeks(2)));
        CountDownLatch start = new CountDownLatch(1);
        Callable<Boolean> create =
                () -> {
                    start.await();
                    return service.create(A, LAST_WEEK);
                };
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Boolean> first = pool.submit(create);
            Future<Boolean> second = pool.submit(create);
            start.countDown();

            List<Boolean> results =
                    List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));

            assertThat(results).containsOnlyOnce(true);
        } finally {
            pool.shutdownNow();
        }
        assertThat(reports.findAll().stream().filter(r -> r.getMemberId() == A)).hasSize(1);
        // 기록이 없는 주라 AI를 부르지 않았다
        verify(commentWriter, never()).write(any());
    }

    // 리뷰 V4: 대상 회원은 첫 계획 시작일이 그 주 일요일 이하인 회원이고, 버전이 여럿이어도 한 번만 나온다
    @Test
    void 대상_회원_조회는_첫_계획_시작일로_고른다() {
        LocalDate sunday = LAST_WEEK.plusDays(6);
        CoachingPlan first =
                CoachingPlan.byFormula(A, INPUT, new TargetCalculator(), LAST_WEEK.minusWeeks(2));
        first.close(LAST_WEEK);
        plans.saveAndFlush(first);
        plans.saveAndFlush(CoachingPlan.byFormula(A, INPUT, new TargetCalculator(), LAST_WEEK));
        plans.saveAndFlush(
                CoachingPlan.byFormula(B, INPUT, new TargetCalculator(), sunday.plusDays(1)));

        List<Long> members = plans.findMemberIdsStartedOnOrBefore(sunday);

        assertThat(members).containsOnlyOnce(A).doesNotContain(B);
        assertThat(plans.findMemberIdsStartedOnOrBefore(sunday.plusDays(1))).contains(A, B);
    }

    // T14
    @Test
    void 알림은_리포트마다_한_번_보내고_보낸_시각을_적는다() {
        reports.saveAndFlush(report(A, LAST_WEEK));
        reports.saveAndFlush(report(B, LAST_WEEK));
        reports.saveAndFlush(report(B, LAST_WEEK.minusWeeks(1)));

        assertThat(notifications.notifyLastWeek()).isEqualTo(2);
        assertThat(notifications.notifyLastWeek()).isZero();

        verify(notifier).notifyArrival(A, LAST_WEEK);
        verify(notifier).notifyArrival(B, LAST_WEEK);
        verify(notifier, never()).notifyArrival(eq(B), eq(LAST_WEEK.minusWeeks(1)));
        assertThat(reports.findByMemberIdAndWeekStartDate(A, LAST_WEEK).orElseThrow().isNotified())
                .isTrue();
        assertThat(
                        reports.findByMemberIdAndWeekStartDate(B, LAST_WEEK.minusWeeks(1))
                                .orElseThrow()
                                .isNotified())
                .isFalse();
    }

    // T22
    @Test
    void 탈퇴하면_그_회원의_리포트만_지운다() {
        reports.saveAndFlush(report(A, LAST_WEEK));
        reports.saveAndFlush(report(A, LAST_WEEK.minusWeeks(1)));
        reports.saveAndFlush(report(B, LAST_WEEK));

        eraser.erase(A);

        assertThat(reports.findFirstByMemberIdOrderByWeekStartDateDesc(A)).isEmpty();
        assertThat(reports.findByMemberIdAndWeekStartDate(B, LAST_WEEK)).isPresent();
    }

    static WeeklyReport report(long memberId, LocalDate week) {
        return WeeklyReport.of(memberId, week, week, content());
    }

    static WeeklyReportContent content() {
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
                new Comment("이번 주에는 식단을 잘 지켰어요.", CommentSource.AI));
    }
}
