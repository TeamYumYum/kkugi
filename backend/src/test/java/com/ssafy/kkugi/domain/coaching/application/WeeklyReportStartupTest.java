package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;

// 리뷰 V1·V2와 플랜 T13·T16. 서버 시작 때 하루 목표 판정 → 주간 운동 마감 → 리포트 생성 → 도착 알림 순서로 부르고,
// 생성은 월요일 00:30, 알림은 09:00이 지났을 때만 부른다.
class WeeklyReportStartupTest {

    private final DailyGoalJudgmentService dailyGoals = mock(DailyGoalJudgmentService.class);
    private final WeeklyWorkoutJudgmentService weeklyWorkouts =
            mock(WeeklyWorkoutJudgmentService.class);
    private final WeeklyReportService reports = mock(WeeklyReportService.class);
    private final WeeklyReportNotificationService notifications =
            mock(WeeklyReportNotificationService.class);

    // 한국 시간 = UTC + 9. 2026-11-16은 월요일이다
    private WeeklyReportStartup startupAt(String utc) {
        return startupWith(new CoachingToday(Clock.fixed(Instant.parse(utc), ZoneOffset.UTC)));
    }

    private WeeklyReportStartup startupWith(CoachingToday today) {
        return new WeeklyReportStartup(dailyGoals, weeklyWorkouts, reports, notifications, today);
    }

    @Test
    void 시작_리스너는_이것_하나다() throws Exception {
        EventListener listener =
                WeeklyReportStartup.class.getMethod("onStartup").getAnnotation(EventListener.class);

        assertThat(listener.value()).containsExactly(ApplicationReadyEvent.class);
    }

    // V1·V2
    @Test
    void 판정_마감_생성_알림_순서로_부른다() {
        // 월요일 10:00
        startupAt("2026-11-16T01:00:00Z").onStartup();

        InOrder order = inOrder(dailyGoals, weeklyWorkouts, reports, notifications);
        order.verify(dailyGoals).judgeUnjudgedDays();
        order.verify(weeklyWorkouts).closeUnjudgedWeeks();
        order.verify(reports).createLastWeek();
        order.verify(notifications).notifyLastWeek();
    }

    // T13
    @Test
    void 월요일_00시30분_전이면_판정만_하고_만들지_않는다() {
        // 월요일 00:10
        startupAt("2026-11-15T15:10:00Z").onStartup();

        verify(dailyGoals).judgeUnjudgedDays();
        verify(weeklyWorkouts).closeUnjudgedWeeks();
        verify(reports, never()).createLastWeek();
        verify(notifications, never()).notifyLastWeek();
    }

    // T16
    @Test
    void 월요일_09시_전이면_만들기만_하고_알림은_보내지_않는다() {
        // 월요일 08:50
        startupAt("2026-11-15T23:50:00Z").onStartup();

        verify(reports).createLastWeek();
        verify(notifications, never()).notifyLastWeek();
    }

    @Test
    void 한_단계가_실패해도_다음_단계로_간다() {
        willThrow(new IllegalStateException("db down")).given(weeklyWorkouts).closeUnjudgedWeeks();
        willThrow(new IllegalStateException("ai down")).given(reports).createLastWeek();

        assertThatCode(() -> startupAt("2026-11-16T01:00:00Z").onStartup())
                .doesNotThrowAnyException();

        verify(notifications).notifyLastWeek();
    }

    // 다른 테스트가 시계 부품을 목으로 바꿔도 서버 시작이 실패하지 않는다
    @Test
    void 시계를_읽지_못해도_서버_시작을_막지_않는다() {
        assertThatCode(() -> startupWith(mock(CoachingToday.class)).onStartup())
                .doesNotThrowAnyException();

        verify(dailyGoals).judgeUnjudgedDays();
        verify(reports, never()).createLastWeek();
        verify(notifications, never()).notifyLastWeek();
    }
}
