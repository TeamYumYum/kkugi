package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import com.ssafy.kkugi.domain.coaching.event.WeeklyWorkoutGoalJudged;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutJudgment;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutJudgmentRepository;
import com.ssafy.kkugi.global.event.DurableEventPublisher;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.dao.DataIntegrityViolationException;

// 플랜 S15P31E101-815 T1. 판정 행을 내보낸 뒤에 내구 발행을 한 번 한다. 저장이 실패하면 발행하지 않는다(D5).
class WeeklyWorkoutJudgeWriterTest {

    private static final LocalDate WEEK = LocalDate.of(2026, 10, 19);

    private final WeeklyWorkoutJudgmentRepository repository =
            mock(WeeklyWorkoutJudgmentRepository.class);
    private final DurableEventPublisher publisher = mock(DurableEventPublisher.class);
    private final WeeklyWorkoutJudgeWriter writer =
            new WeeklyWorkoutJudgeWriter(repository, publisher);

    @Test
    void 판정하면_내구_발행한다() {
        WeeklyWorkoutJudgment judgment = judgment(3);

        writer.write(judgment);

        InOrder order = inOrder(repository, publisher);
        order.verify(repository).saveAndFlush(judgment);
        order.verify(publisher).publish(new WeeklyWorkoutGoalJudged(7L, WEEK, true));
        verifyNoMoreInteractions(publisher);
    }

    @Test
    void 미달성도_발행한다() {
        writer.write(judgment(2));

        verify(publisher).publish(new WeeklyWorkoutGoalJudged(7L, WEEK, false));
        verifyNoMoreInteractions(publisher);
    }

    @Test
    void 저장이_실패하면_발행하지_않는다() {
        WeeklyWorkoutJudgment judgment = judgment(3);
        DataIntegrityViolationException failure = new DataIntegrityViolationException("uk");
        willThrow(failure).given(repository).saveAndFlush(judgment);

        assertThatThrownBy(() -> writer.write(judgment)).isSameAs(failure);

        verify(publisher, never()).publish(any());
    }

    private static WeeklyWorkoutJudgment judgment(int counted) {
        return WeeklyWorkoutJudgment.of(7L, WEEK, counted, 3, WEEK.plusDays(2).atTime(9, 0));
    }
}
