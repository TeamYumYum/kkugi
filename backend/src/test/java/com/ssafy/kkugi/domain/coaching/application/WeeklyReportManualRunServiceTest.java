package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.CommentSource;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportRepository;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.lang.reflect.RecordComponent;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

// 플랜 S15P31E101-520 T4·T5·T6·T9. 순서와 오류만 본다. 실제 DB는 WeeklyReportManualRunPersistenceTest가 본다.
class WeeklyReportManualRunServiceTest {

    private static final long MEMBER = 7L;
    private static final LocalDate THIS_WEEK = LocalDate.of(2026, 11, 2);
    private static final LocalDate LAST_WEEK = THIS_WEEK.minusWeeks(1);

    private final WeeklyReportService reports = mock(WeeklyReportService.class);
    private final WeeklyReportWriter writer = mock(WeeklyReportWriter.class);
    private final WeeklyReportNotificationService notifications =
            mock(WeeklyReportNotificationService.class);
    private final WeeklyReportRepository repository = mock(WeeklyReportRepository.class);
    private final CoachingToday today = mock(CoachingToday.class);
    private final WeeklyReportManualRunService service =
            new WeeklyReportManualRunService(reports, writer, notifications, repository, today);

    @BeforeEach
    void thisWeek() {
        given(today.weekStart()).willReturn(THIS_WEEK);
    }

    // T4
    @Test
    void 대상이_아니면_지우지_않는다() {
        given(reports.isTarget(MEMBER, LAST_WEEK)).willReturn(false);

        assertThatThrownBy(() -> service.run(MEMBER, LAST_WEEK))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));

        verify(writer, never()).delete(anyLong(), any());
        verify(reports, never()).create(anyLong(), any());
        verify(notifications, never()).notifyNow(anyLong(), any());
    }

    // T2 보조: 날짜 규칙은 대상 확인보다 먼저다
    @Test
    void 월요일이_아니거나_이번_주보다_늦으면_대상도_보지_않는다() {
        for (LocalDate week :
                new LocalDate[] {LAST_WEEK.plusDays(1), THIS_WEEK, THIS_WEEK.plusWeeks(1)}) {
            assertThatThrownBy(() -> service.run(MEMBER, week))
                    .isInstanceOfSatisfying(
                            BusinessException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
        }
        verify(reports, never()).isTarget(anyLong(), any());
        verify(writer, never()).delete(anyLong(), any());
    }

    // T5
    @Test
    void 지우고_만들고_알린다() {
        given(reports.isTarget(MEMBER, LAST_WEEK)).willReturn(true);
        given(reports.create(MEMBER, LAST_WEEK)).willReturn(true);
        given(notifications.notifyNow(MEMBER, LAST_WEEK)).willReturn(true);
        given(repository.findByMemberIdAndWeekStartDate(MEMBER, LAST_WEEK))
                .willReturn(Optional.of(WeeklyReportPersistenceTest.report(MEMBER, LAST_WEEK)));

        WeeklyReportManualRunService.Result result = service.run(MEMBER, LAST_WEEK);

        InOrder order = inOrder(writer, reports, notifications);
        order.verify(writer).delete(MEMBER, LAST_WEEK);
        order.verify(reports).create(MEMBER, LAST_WEEK);
        order.verify(notifications).notifyNow(MEMBER, LAST_WEEK);
        assertThat(result)
                .isEqualTo(
                        new WeeklyReportManualRunService.Result(
                                MEMBER, LAST_WEEK, CommentSource.AI, true));
    }

    // 리뷰 X3: 지운 뒤 다시 만들기가 실패하면 예외를 그대로 올리고 알리지 않는다
    @Test
    void 다시_만들기가_실패하면_예외를_올리고_알리지_않는다() {
        given(reports.isTarget(MEMBER, LAST_WEEK)).willReturn(true);
        given(reports.create(MEMBER, LAST_WEEK)).willThrow(new IllegalStateException("db down"));

        assertThatThrownBy(() -> service.run(MEMBER, LAST_WEEK))
                .isInstanceOf(IllegalStateException.class);

        verify(writer).delete(MEMBER, LAST_WEEK);
        verify(notifications, never()).notifyNow(anyLong(), any());
    }

    // T6
    @Test
    void 만들기가_밀리면_409이고_알리지_않는다() {
        given(reports.isTarget(MEMBER, LAST_WEEK)).willReturn(true);
        given(reports.create(MEMBER, LAST_WEEK)).willReturn(false);

        assertThatThrownBy(() -> service.run(MEMBER, LAST_WEEK))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CONFLICT));

        verify(notifications, never()).notifyNow(anyLong(), any());
    }

    // T9
    @Test
    void 결과에_리포트_내용을_싣지_않는다() {
        assertThat(
                        Arrays.stream(
                                        WeeklyReportManualRunService.Result.class
                                                .getRecordComponents())
                                .map(RecordComponent::getName))
                .containsExactly("memberId", "weekStartDate", "commentSource", "notified");
    }
}
