package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;

import java.lang.reflect.Method;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;

// 플랜 S15P31E101-460 T13·T16의 정기 실행 부분. 생성은 월요일 00:30, 알림은 09:00에 돈다. 시작 때 실행은
// WeeklyReportStartupTest가 본다.
class WeeklyReportSchedulerTest {

    @Test
    void 생성은_월요일_00시30분_한국_시간이다() throws Exception {
        Scheduled scheduled =
                WeeklyReportScheduler.class.getMethod("atMonday").getAnnotation(Scheduled.class);

        assertThat(scheduled.cron()).isEqualTo("0 30 0 * * MON");
        assertThat(scheduled.zone()).isEqualTo("Asia/Seoul");
    }

    @Test
    void 알림은_월요일_09시_한국_시간이다() throws Exception {
        Scheduled scheduled =
                WeeklyReportNotificationScheduler.class
                        .getMethod("atMondayMorning")
                        .getAnnotation(Scheduled.class);

        assertThat(scheduled.cron()).isEqualTo("0 0 9 * * MON");
        assertThat(scheduled.zone()).isEqualTo("Asia/Seoul");
    }

    // 리뷰 V1·V2: 시작 때 실행은 WeeklyReportStartup 한 곳에서만 정해진 순서로 돈다
    @Test
    void 두_스케줄러에는_시작_리스너가_없다() {
        assertThat(eventListeners(WeeklyReportScheduler.class)).isZero();
        assertThat(eventListeners(WeeklyReportNotificationScheduler.class)).isZero();
    }

    @Test
    void 정기_작업_전체가_실패해도_예외가_나가지_않는다() {
        WeeklyReportService service = mock(WeeklyReportService.class);
        willThrow(new IllegalStateException("db down")).given(service).createLastWeek();
        WeeklyReportNotificationService notifications = mock(WeeklyReportNotificationService.class);
        willThrow(new IllegalStateException("db down")).given(notifications).notifyLastWeek();

        assertThatCode(() -> new WeeklyReportScheduler(service).atMonday())
                .doesNotThrowAnyException();
        assertThatCode(() -> new WeeklyReportNotificationScheduler(notifications).atMondayMorning())
                .doesNotThrowAnyException();
    }

    private static long eventListeners(Class<?> type) {
        Method[] methods = type.getDeclaredMethods();
        return Arrays.stream(methods)
                .filter(m -> m.isAnnotationPresent(EventListener.class))
                .count();
    }
}
