package com.ssafy.kkugi.domain.coaching.event;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.ssafy.kkugi.domain.coaching.application.StartWeightService;
import com.ssafy.kkugi.domain.member.event.MemberOnboarded;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

// ADR-0036 T3. 실패를 삼키면 처리됨이 되어 다시 전달되지 않으므로 예외를 그대로 던진다.
class WeightRecordOnboardingHandlerTest {

    private final StartWeightService startWeightService = mock(StartWeightService.class);
    private final WeightRecordOnboardingHandler handler =
            new WeightRecordOnboardingHandler(startWeightService);

    @Test
    void throwsFailureForRedelivery() {
        given(startWeightService.recordStartWeight(1L, LocalDate.of(2026, 10, 20)))
                .willThrow(new IllegalStateException("db down"));

        assertThatThrownBy(() -> handler.on(new MemberOnboarded(1L, LocalDate.of(2026, 10, 20))))
                .isInstanceOf(IllegalStateException.class);
    }
}
