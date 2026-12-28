package com.ssafy.kkugi.domain.coaching.event;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import com.ssafy.kkugi.domain.coaching.application.CoachingPlanService;
import com.ssafy.kkugi.domain.member.event.MemberOnboarded;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

// ADR-0036 T4. 실패를 삼키면 처리됨이 되어 다시 전달되지 않으므로 예외를 그대로 던진다.
class CoachingPlanOnboardingHandlerTest {

    private final CoachingPlanService planService = mock(CoachingPlanService.class);
    private final CoachingPlanOnboardingHandler handler =
            new CoachingPlanOnboardingHandler(planService);

    @Test
    void throwsFailureForRedelivery() {
        doThrow(new IllegalStateException("db down")).when(planService).ensurePlan(1L);

        assertThatThrownBy(() -> handler.on(new MemberOnboarded(1L, LocalDate.of(2026, 10, 20))))
                .isInstanceOf(IllegalStateException.class);
    }
}
