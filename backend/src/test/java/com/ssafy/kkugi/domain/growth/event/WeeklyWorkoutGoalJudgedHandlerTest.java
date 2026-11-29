package com.ssafy.kkugi.domain.growth.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.coaching.event.WeeklyWorkoutGoalJudged;
import com.ssafy.kkugi.domain.growth.application.GrowthService;
import com.ssafy.kkugi.global.event.DurableEventPublisher;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import java.lang.reflect.Method;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

// 플랜 S15P31E101-259 T17, S15P31E101-815 T2·T3. 판정이 커밋되면 Growth에 넘기고, 롤백되면 넘기지 않는다. 반영이 실패하면 예외를 던져
// 다시 전달되게 한다(815 D3).
@org.springframework.test.context.jdbc.Sql("/growth/badge-definitions.sql")
@SpringBootTest
class WeeklyWorkoutGoalJudgedHandlerTest {

    private static final String HANDLER = "growth.streak-on-weekly-workout-goal-judged";
    private static final LocalDate WEEK = LocalDate.of(2026, 10, 19);

    @Autowired private DurableEventPublisher publisher;
    @Autowired private WeeklyWorkoutGoalJudgedHandler handler;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ApplicationContext context;
    @MockitoBean private GrowthService growthService;

    @BeforeEach
    @AfterEach
    void cleanUp() {
        EventExecutorIdle.waitFor(eventExecutor);
        jdbc.update("delete from event_publication where handler_id = ?", HANDLER);
    }

    private void publishIn(boolean commit, WeeklyWorkoutGoalJudged event) {
        transactionTemplate.executeWithoutResult(
                status -> {
                    publisher.publish(event);
                    if (!commit) {
                        status.setRollbackOnly();
                    }
                });
        EventExecutorIdle.waitFor(eventExecutor);
    }

    private List<LocalDateTime> processedAts() {
        return jdbc.queryForList(
                "select processed_at from event_publication where handler_id = ?",
                LocalDateTime.class,
                HANDLER);
    }

    @Test
    void appliesAfterCommit() {
        publishIn(true, new WeeklyWorkoutGoalJudged(7L, WEEK, true));

        verify(growthService).applyWeeklyResult(7L, WEEK, true);
        assertThat(processedAts()).singleElement().isNotNull();
    }

    @Test
    void ignoresRolledBackJudgment() {
        publishIn(false, new WeeklyWorkoutGoalJudged(7L, WEEK, true));

        verify(growthService, never()).applyWeeklyResult(anyLong(), any(), anyBoolean());
        assertThat(processedAts()).isEmpty();
    }

    // 815 T2, D3. 이전 이름은 growthFailureIsLoggedOnly다
    @Test
    void 반영에_실패하면_예외를_던진다() {
        IllegalStateException failure = new IllegalStateException("growth down");
        willThrow(failure).given(growthService).applyWeeklyResult(7L, WEEK, false);

        assertThatThrownBy(() -> handler.on(new WeeklyWorkoutGoalJudged(7L, WEEK, false)))
                .isSameAs(failure);
        verify(growthService).applyWeeklyResult(7L, WEEK, false);
    }

    // 예외를 던진 전달은 처리됨이 되지 않는다. 발행한 쪽은 예외를 받지 않는다
    @Test
    void 반영에_실패하면_미처리로_남고_발행한_쪽은_정상으로_끝난다() {
        willThrow(new IllegalStateException("growth down"))
                .given(growthService)
                .applyWeeklyResult(7L, WEEK, false);

        publishIn(true, new WeeklyWorkoutGoalJudged(7L, WEEK, false));

        verify(growthService).applyWeeklyResult(7L, WEEK, false);
        assertThat(processedAts()).hasSize(1).containsOnlyNulls();
    }

    // S15P31E101-156 T8. 잠금 실패는 다시 시도한다
    @Test
    void lockFailureIsRetried() {
        willThrow(new PessimisticLockingFailureException("lock wait"))
                .willDoNothing()
                .given(growthService)
                .applyWeeklyResult(7L, WEEK, true);

        publishIn(true, new WeeklyWorkoutGoalJudged(7L, WEEK, true));

        verify(growthService, times(2)).applyWeeklyResult(7L, WEEK, true);
        assertThat(processedAts()).singleElement().isNotNull();
    }

    // S15P31E101-156 T8, 815 T2. 끝내 실패하면 던진다. 이전 이름은 exhaustedRetriesAreLoggedOnly다
    @Test
    void 잠금_실패가_소진되면_예외를_던진다() {
        willThrow(new PessimisticLockingFailureException("lock wait"))
                .given(growthService)
                .applyWeeklyResult(7L, WEEK, true);

        assertThatThrownBy(() -> handler.on(new WeeklyWorkoutGoalJudged(7L, WEEK, true)))
                .isInstanceOf(PessimisticLockingFailureException.class);

        verify(growthService, times(4)).applyWeeklyResult(7L, WEEK, true);
    }

    // 815 T3, D2. 목록 빈은 global.event 밖에서 보이지 않으므로 클래스 이름으로 찾아 실제 등록 결과를 읽는다
    @Test
    void 내구_핸들러로_등록된다() throws Exception {
        Object registry =
                context.getBean(
                        Class.forName("com.ssafy.kkugi.global.event.DurableEventHandlerRegistry"));

        List<?> registered =
                ReflectionTestUtils.invokeMethod(
                        registry, "handlersFor", WeeklyWorkoutGoalJudged.class);

        assertThat(registered)
                .extracting("id", "eventType")
                .containsExactly(tuple(HANDLER, WeeklyWorkoutGoalJudged.class));
        Method on =
                WeeklyWorkoutGoalJudgedHandler.class.getMethod("on", WeeklyWorkoutGoalJudged.class);
        assertThat(AnnotatedElementUtils.hasAnnotation(on, Async.class)).isFalse();
        assertThat(AnnotatedElementUtils.hasAnnotation(on, TransactionalEventListener.class))
                .isFalse();
    }
}
