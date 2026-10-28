package com.ssafy.kkugi.domain.coaching.application;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

import com.ssafy.kkugi.domain.coaching.model.ActivityLevel;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.DailyGoalRepository;
import com.ssafy.kkugi.domain.coaching.model.Gender;
import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.coaching.model.TargetCalculator;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

// 플랜 S15P31E101-313 구현 중 추가(6장). compose MySQL에서 프로필 수정과 다시 계산을 겹쳐 보내자, 잠그기 전에 읽은 옛 프로필로 새 버전이 열리고
// 그 사이 켜진 대기가 지워졌다. 그래서 입력(프로필, 최신 체중)은 오늘 하루 목표와 열린 계획을 잠근 뒤에 읽는다.
class CoachingPlanWriterTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 28);
    private static final PlanInput INPUT =
            new PlanInput(
                    Gender.FEMALE,
                    LocalDate.of(1996, 3, 1),
                    new BigDecimal("160"),
                    new BigDecimal("60"),
                    HealthGoal.LOSE,
                    ActivityLevel.MODERATE);

    private final CoachingPlanRepository plans = mock(CoachingPlanRepository.class);
    private final DailyGoalRepository dailyGoals = mock(DailyGoalRepository.class);

    @SuppressWarnings("unchecked")
    private final Supplier<Optional<PlanInput>> input = mock(Supplier.class);

    private final CoachingPlanWriter writer = new CoachingPlanWriter(plans, dailyGoals);

    @Test
    void readsInputAfterLock() {
        CoachingPlan open = CoachingPlan.byFormula(1L, INPUT, new TargetCalculator(), TODAY);
        given(dailyGoals.findForUpdate(1L, TODAY)).willReturn(Optional.empty());
        given(plans.findOpenForUpdate(1L)).willReturn(Optional.of(open));
        given(input.get()).willReturn(Optional.of(INPUT));
        given(plans.saveAndFlush(any())).willAnswer(call -> call.getArgument(0));

        writer.replace(1L, input, TODAY);

        InOrder order = inOrder(dailyGoals, plans, input);
        order.verify(dailyGoals).findForUpdate(1L, TODAY);
        order.verify(plans).findOpenForUpdate(1L);
        order.verify(input).get();
        order.verify(plans).flush();
        order.verify(plans).saveAndFlush(any());
    }
}
