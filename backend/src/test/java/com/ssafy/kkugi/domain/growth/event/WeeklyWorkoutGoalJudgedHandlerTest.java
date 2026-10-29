package com.ssafy.kkugi.domain.growth.event;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.coaching.event.WeeklyWorkoutGoalJudged;
import com.ssafy.kkugi.domain.growth.application.GrowthService;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

// 플랜 S15P31E101-259 T17. 판정이 커밋되면 Growth에 넘기고, 롤백되면 넘기지 않는다. 반영이 실패해도 예외를 밖으로 던지지 않는다(D8).
@org.springframework.test.context.jdbc.Sql("/growth/badge-definitions.sql")
@SpringBootTest
class WeeklyWorkoutGoalJudgedHandlerTest {

    private static final LocalDate WEEK = LocalDate.of(2026, 10, 19);

    @Autowired private ApplicationEventPublisher publisher;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @Autowired private TransactionTemplate transactionTemplate;
    @MockitoBean private GrowthService growthService;

    private void publishIn(boolean commit, WeeklyWorkoutGoalJudged event) {
        transactionTemplate.executeWithoutResult(
                status -> {
                    publisher.publishEvent(event);
                    if (!commit) {
                        status.setRollbackOnly();
                    }
                });
        EventExecutorIdle.waitFor(eventExecutor);
    }

    @Test
    void appliesAfterCommit() {
        publishIn(true, new WeeklyWorkoutGoalJudged(7L, WEEK, true));

        verify(growthService).applyWeeklyResult(7L, WEEK, true);
    }

    @Test
    void ignoresRolledBackJudgment() {
        publishIn(false, new WeeklyWorkoutGoalJudged(7L, WEEK, true));

        verify(growthService, never()).applyWeeklyResult(anyLong(), any(), anyBoolean());
    }

    @Test
    void growthFailureIsLoggedOnly() {
        willThrow(new IllegalStateException("growth down"))
                .given(growthService)
                .applyWeeklyResult(7L, WEEK, false);

        assertThatCode(() -> publishIn(true, new WeeklyWorkoutGoalJudged(7L, WEEK, false)))
                .doesNotThrowAnyException();
        verify(growthService).applyWeeklyResult(7L, WEEK, false);
    }

    // S15P31E101-156 T8. 잠금 실패는 다시 시도하고, 끝내 실패해도 던지지 않는다
    @Test
    void lockFailureIsRetried() {
        willThrow(new PessimisticLockingFailureException("lock wait"))
                .willDoNothing()
                .given(growthService)
                .applyWeeklyResult(7L, WEEK, true);

        publishIn(true, new WeeklyWorkoutGoalJudged(7L, WEEK, true));

        verify(growthService, times(2)).applyWeeklyResult(7L, WEEK, true);
    }

    @Test
    void exhaustedRetriesAreLoggedOnly() {
        willThrow(new PessimisticLockingFailureException("lock wait"))
                .given(growthService)
                .applyWeeklyResult(7L, WEEK, true);

        assertThatCode(() -> publishIn(true, new WeeklyWorkoutGoalJudged(7L, WEEK, true)))
                .doesNotThrowAnyException();

        verify(growthService, times(4)).applyWeeklyResult(7L, WEEK, true);
    }
}
