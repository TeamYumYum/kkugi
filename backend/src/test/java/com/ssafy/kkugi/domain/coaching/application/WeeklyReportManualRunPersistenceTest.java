package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.coaching.model.ActivityLevel;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.Gender;
import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.coaching.model.TargetCalculator;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReport;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.CommentSource;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.DietLevel;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportRepository;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

// 플랜 S15P31E101-520 T7. 실제 DB와 트랜잭션으로 그 회원·그 주만 다시 만들고 알림을 한 번 보내는지 본다.
@SpringBootTest
class WeeklyReportManualRunPersistenceTest {

    private static final long A = 95_201L;
    private static final long B = 95_202L;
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

    @Autowired private WeeklyReportManualRunService service;
    @Autowired private WeeklyReportRepository reports;
    @Autowired private CoachingPlanRepository plans;
    @Autowired private CoachingMemberEraser eraser;
    @MockitoBean private WeeklyReportNotifier notifier;
    @MockitoBean private WeeklyReportCommentWriter commentWriter;

    @AfterEach
    void cleanUp() {
        eraser.erase(A);
        eraser.erase(B);
    }

    // T7
    @Test
    void 그_회원_그_주만_새로_만들고_알림을_한_번_보낸다() {
        plans.saveAndFlush(
                CoachingPlan.byFormula(A, INPUT, new TargetCalculator(), LAST_WEEK.minusWeeks(2)));
        reports.saveAndFlush(notified(A, LAST_WEEK));
        reports.saveAndFlush(notified(A, LAST_WEEK.minusWeeks(1)));
        reports.saveAndFlush(notified(B, LAST_WEEK));

        WeeklyReportManualRunService.Result result = service.run(A, LAST_WEEK);

        // 기록이 없는 주라 새 내용은 기록 없음과 정해 둔 문구다. 옛 내용(FAIR, AI)과 다르다
        WeeklyReport renewed = reports.findByMemberIdAndWeekStartDate(A, LAST_WEEK).orElseThrow();
        assertThat(renewed.getContent().diet().level()).isEqualTo(DietLevel.NO_RECORD);
        assertThat(renewed.getContent().comment().source()).isEqualTo(CommentSource.FIXED);
        assertThat(renewed.isNotified()).isTrue();
        assertThat(result.notified()).isTrue();
        assertThat(result.commentSource()).isEqualTo(CommentSource.FIXED);
        verify(notifier, times(1)).notifyArrival(anyLong(), any());
        verify(notifier).notifyArrival(A, LAST_WEEK);

        // 같은 회원의 다른 주와 다른 회원의 같은 주는 그대로다
        assertThat(
                        reports.findByMemberIdAndWeekStartDate(A, LAST_WEEK.minusWeeks(1))
                                .orElseThrow()
                                .getContent())
                .isEqualTo(WeeklyReportPersistenceTest.content());
        assertThat(reports.findByMemberIdAndWeekStartDate(B, LAST_WEEK).orElseThrow().getContent())
                .isEqualTo(WeeklyReportPersistenceTest.content());
    }

    private static WeeklyReport notified(long memberId, LocalDate week) {
        WeeklyReport report = WeeklyReportPersistenceTest.report(memberId, week);
        report.markNotified(LocalDateTime.of(2026, 1, 1, 9, 0));
        return report;
    }
}
