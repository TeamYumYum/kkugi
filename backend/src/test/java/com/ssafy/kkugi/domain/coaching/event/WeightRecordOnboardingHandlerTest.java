package com.ssafy.kkugi.domain.coaching.event;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.ssafy.kkugi.domain.coaching.application.StartWeightService;
import com.ssafy.kkugi.domain.member.event.MemberOnboarded;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

// S15P31E101-230 플랜 T8. 온보딩은 이미 커밋되었으므로 시작 체중 기록이 실패해도 예외를 밖으로 내지 않는다.
class WeightRecordOnboardingHandlerTest {

    private final StartWeightService startWeightService = mock(StartWeightService.class);
    private final WeightRecordOnboardingHandler handler =
            new WeightRecordOnboardingHandler(startWeightService);

    @Test
    void swallowsFailure() {
        given(startWeightService.recordStartWeight(1L))
                .willThrow(new IllegalStateException("db down"));

        assertThatCode(() -> handler.on(new MemberOnboarded(1L, LocalDate.of(2026, 10, 20))))
                .doesNotThrowAnyException();
    }
}
