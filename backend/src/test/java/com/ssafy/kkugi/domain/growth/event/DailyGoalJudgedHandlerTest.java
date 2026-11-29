package com.ssafy.kkugi.domain.growth.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.coaching.event.DailyGoalJudged;
import com.ssafy.kkugi.domain.growth.application.GrowthService;
import com.ssafy.kkugi.global.event.EventRetry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.lang.reflect.Method;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.event.TransactionalEventListener;

// 플랜 S15P31E101-167 T8b, S15P31E101-814 T2·T3. 판정 결과를 Growth에 넘기고, 반영이 실패하면 예외를 던져 다시 전달되게 한다.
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

    // 814 T2, D3
    @Test
    void 반영에_실패하면_예외를_던진다() {
        IllegalStateException failure = new IllegalStateException("growth down");
        willThrow(failure).given(growthService).applyDailyResult(7L, DAY, true);

        assertThatThrownBy(() -> handler.on(new DailyGoalJudged(7L, DAY, true))).isSameAs(failure);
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

        assertThatThrownBy(() -> handler.on(new DailyGoalJudged(7L, DAY, true)))
                .isInstanceOf(PessimisticLockingFailureException.class);

        verify(growthService, times(4)).applyDailyResult(7L, DAY, true);
        assertThat(
                        meters.get("kkugi.event.retry.exhausted")
                                .tag("handler", "DailyGoalJudgedHandler")
                                .counter()
                                .count())
                .isEqualTo(1);
    }

    // 814 T3, D2. 목록 빈은 global.event 밖에서 보이지 않으므로 이름으로 올려 실제 등록 결과를 읽는다
    @Test
    void 내구_핸들러로_등록된다() throws Exception {
        Class<?> registryType =
                Class.forName("com.ssafy.kkugi.global.event.DurableEventHandlerRegistry");

        new ApplicationContextRunner()
                .withBean(registryType)
                .withBean(DailyGoalJudgedHandler.class, () -> handler)
                .run(
                        context -> {
                            assertThat(context).hasNotFailed();
                            List<?> registered =
                                    ReflectionTestUtils.invokeMethod(
                                            context.getBean(registryType),
                                            "handlersFor",
                                            DailyGoalJudged.class);
                            assertThat(registered)
                                    .extracting("id", "eventType")
                                    .containsExactly(
                                            tuple(
                                                    "growth.streak-on-daily-goal-judged",
                                                    DailyGoalJudged.class));
                        });

        Method on = DailyGoalJudgedHandler.class.getMethod("on", DailyGoalJudged.class);
        assertThat(AnnotatedElementUtils.hasAnnotation(on, Async.class)).isFalse();
        assertThat(AnnotatedElementUtils.hasAnnotation(on, TransactionalEventListener.class))
                .isFalse();
    }
}
