package com.ssafy.kkugi.domain.growth.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.coaching.event.DailyGoalJudged;
import com.ssafy.kkugi.domain.growth.application.GrowthService;
import com.ssafy.kkugi.global.event.EventRetry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.dao.PessimisticLockingFailureException;

// 플랜 T8b. 판정 결과를 Growth에 넘기고, 반영이 실패해도 예외를 밖으로 던지지 않는다(판정은 이미 커밋됨).
// S15P31E101-156 T8. 잠금 실패는 다시 시도하고, 끝내 실패하면 지표를 남긴다.
class DailyGoalJudgedHandlerTest {

    private static final LocalDate DAY = LocalDate.of(2026, 10, 21);

    private final GrowthService growthService = mock(GrowthService.class);
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final DailyGoalJudgedHandler handler =
            new DailyGoalJudgedHandler(growthService, new EventRetry(meters));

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
        verify(growthService).applyDailyResult(7L, DAY, true);
    }

    @Test
    void lockFailureIsRetried() {
        willThrow(new PessimisticLockingFailureException("lock wait"))
                .willDoNothing()
                .given(growthService)
                .applyDailyResult(7L, DAY, true);

        handler.on(new DailyGoalJudged(7L, DAY, true));

        verify(growthService, times(2)).applyDailyResult(7L, DAY, true);
        assertThat(meters.find("kkugi.event.retry.exhausted").counter()).isNull();
    }

    @Test
    void exhaustedRetriesAreCounted() {
        willThrow(new PessimisticLockingFailureException("lock wait"))
                .given(growthService)
                .applyDailyResult(7L, DAY, true);

        assertThatCode(() -> handler.on(new DailyGoalJudged(7L, DAY, true)))
                .doesNotThrowAnyException();

        verify(growthService, times(4)).applyDailyResult(7L, DAY, true);
        assertThat(
                        meters.get("kkugi.event.retry.exhausted")
                                .tag("handler", "DailyGoalJudgedHandler")
                                .counter()
                                .count())
                .isEqualTo(1);
    }
}
