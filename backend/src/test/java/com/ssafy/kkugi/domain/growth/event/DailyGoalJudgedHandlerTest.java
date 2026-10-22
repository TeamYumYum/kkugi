package com.ssafy.kkugi.domain.growth.event;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.coaching.event.DailyGoalJudged;
import com.ssafy.kkugi.domain.growth.application.GrowthService;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

// 플랜 T8b. 판정 결과를 Growth에 넘기고, 반영이 실패해도 예외를 밖으로 던지지 않는다(판정은 이미 커밋됨).
class DailyGoalJudgedHandlerTest {

    private static final LocalDate DAY = LocalDate.of(2026, 10, 21);

    private final GrowthService growthService = mock(GrowthService.class);
    private final DailyGoalJudgedHandler handler = new DailyGoalJudgedHandler(growthService);

    @Test
    void appliesDailyResult() {
        handler.on(new DailyGoalJudged(7L, DAY, false));

        verify(growthService).applyDailyResult(7L, DAY, false);
    }

    @Test
    void handlerFailureIsLoggedOnly() {
        willThrow(new IllegalStateException("growth down"))
                .given(growthService)
                .applyDailyResult(7L, DAY, true);

        assertThatCode(() -> handler.on(new DailyGoalJudged(7L, DAY, true)))
                .doesNotThrowAnyException();
    }
}
