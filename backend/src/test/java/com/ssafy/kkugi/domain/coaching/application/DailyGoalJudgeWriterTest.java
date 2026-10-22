package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.coaching.event.DailyGoalJudged;
import com.ssafy.kkugi.domain.coaching.model.ActivityLevel;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.DailyGoal;
import com.ssafy.kkugi.domain.coaching.model.DailyGoalRepository;
import com.ssafy.kkugi.domain.coaching.model.Gender;
import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.coaching.model.TargetCalculator;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

// 플랜 T10. 판정마다 DailyGoalJudged를 발행하고, 미달성도 발행한다. 이미 판정된 목표는 발행하지 않는다.
class DailyGoalJudgeWriterTest {

    private static final LocalDate DAY = LocalDate.of(2026, 10, 21);
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 22, 0, 0);

    private final DailyGoalRepository repository = mock(DailyGoalRepository.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final DailyGoalJudgeWriter writer = new DailyGoalJudgeWriter(repository, publisher);

    @Test
    void publishesAchieved() {
        given(repository.findForJudgmentById(10L)).willReturn(Optional.of(goal(7L, "1500.0")));

        writer.judge(10L, 1500, NOW);

        assertThat(published()).isEqualTo(new DailyGoalJudged(7L, DAY, true));
    }

    @Test
    void publishesNotAchievedToo() {
        given(repository.findForJudgmentById(10L)).willReturn(Optional.of(goal(7L, "1500.0")));

        writer.judge(10L, 0, NOW);

        assertThat(published()).isEqualTo(new DailyGoalJudged(7L, DAY, false));
    }

    @Test
    void noEventWhenAlreadyJudged() {
        DailyGoal judged = goal(7L, "1500.0");
        judged.judge(1500, NOW);
        given(repository.findForJudgmentById(10L)).willReturn(Optional.of(judged));

        writer.judge(10L, 0, NOW.plusDays(1));

        verify(publisher, never()).publishEvent(any(Object.class));
    }

    private DailyGoalJudged published() {
        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(publisher).publishEvent(event.capture());
        return (DailyGoalJudged) event.getValue();
    }

    private static DailyGoal goal(long memberId, String targetKcal) {
        CoachingPlan plan =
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
                        DAY);
        ReflectionTestUtils.setField(plan, "targetKcal", new BigDecimal(targetKcal));
        return DailyGoal.of(plan, DAY, DAY);
    }
}
