package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.coaching.event.WeeklyWorkoutGoalJudged;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoal;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoalCount;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import java.time.LocalDateTime;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

// 플랜 S15P31E101-259 T16, 플랜 리뷰 F6. 같은 주를 두 판정이 겹쳐 써도 판정 행은 하나, 커밋 뒤 이벤트는 한 번이다(D7).
// Writer는 REQUIRES_NEW라 바깥 트랜잭션으로 감싸도 바로 커밋하므로, 겹침은 Writer 트랜잭션 안의 대기 지점으로 만든다.
// 첫 판정이 행을 쓰고 이벤트를 발행한 뒤 커밋 직전(BEFORE_COMMIT 구독자)에서 멈춘 동안, 두 번째 판정이 같은 주를 쓴다.
// 두 번째 쓰기는 유일 키에서 기다렸다가 첫 판정이 커밋되면 유일 제약에 걸리고, 서비스가 행을 다시 읽어 조용히 끝낸다.
class WeeklyWorkoutJudgeWriterConcurrencyTest extends WeeklyWorkoutJudgmentTestSupport {

    @Test
    void judgesOnce() throws Exception {
        // 다른 테스트가 남긴 같은 핸들러의 기록을 먼저 지워 이 판정의 기록만 센다
        deleteGrowthPublications();
        goals.save(WeeklyWorkoutGoal.from(MEMBER, W1, WeeklyWorkoutGoalCount.of(1)));
        LocalDateTime monday = W1.atTime(9, 0);
        workoutsIn(MEMBER, W1, monday);
        CountDownLatch release = new CountDownLatch(1);
        events.release = release;
        AtomicReference<Throwable> firstError = new AtomicReference<>();
        AtomicReference<Throwable> secondError = new AtomicReference<>();

        Thread first = run(() -> service.judgeAfterWorkout(MEMBER, monday), firstError);
        assertThat(events.holding.await(10, TimeUnit.SECONDS)).isTrue();
        Thread second = run(() -> service.judgeIfAchieved(MEMBER, W1), secondError);
        // 두 번째 쓰기가 유일 키에서 기다리기 시작할 시간을 준 뒤 첫 판정을 커밋시킨다
        Thread.sleep(500);
        release.countDown();
        first.join(10_000);
        second.join(10_000);

        assertThat(firstError.get()).isNull();
        assertThat(secondError.get()).isNull();
        // 두 번째도 쓰기까지 갔다. 즉 존재 확인을 지나 유일 제약에서 걸렸다
        verify(writer, times(2)).write(any());
        assertThat(judgmentsOf(MEMBER)).hasSize(1);
        assertThat(committedFor(MEMBER))
                .containsExactly(new WeeklyWorkoutGoalJudged(MEMBER, W1, true));
        // 발행 기록도 한 줄이고, 전달이 끝나 처리됨이다(S15P31E101-815 T11, D5)
        EventExecutorIdle.waitFor(eventExecutor);
        assertThat(
                        jdbc.queryForList(
                                "select processed_at from event_publication where handler_id = ?",
                                LocalDateTime.class,
                                GROWTH_HANDLER))
                .singleElement()
                .isNotNull();
    }

    private static Thread run(Runnable action, AtomicReference<Throwable> error) {
        Thread thread =
                new Thread(
                        () -> {
                            try {
                                action.run();
                            } catch (Throwable e) {
                                error.set(e);
                            }
                        });
        thread.start();
        return thread;
    }
}
