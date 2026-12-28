package com.ssafy.kkugi.domain.coaching.event;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.coaching.application.WeeklyWorkoutJudgmentService;
import com.ssafy.kkugi.domain.workout.event.WorkoutSessionCompleted;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

// ADR-0036 T4. 내구 핸들러라 실패를 던져야 다시 전달된다. 예외는 발행 기록 장치가 받으므로 운동 저장 요청까지 올라가지 않는다.
class WorkoutSessionCompletedHandlerTest {

    private final WeeklyWorkoutJudgmentService service = mock(WeeklyWorkoutJudgmentService.class);
    private final WorkoutSessionCompletedHandler handler =
            new WorkoutSessionCompletedHandler(service);

    @Test
    void judgmentFailureIsThrownForRedelivery() {
        LocalDateTime endedAt = LocalDateTime.of(2026, 10, 28, 19, 0);
        doThrow(new IllegalStateException("DB 오류"))
                .when(service)
                .judgeAfterWorkout(anyLong(), any());

        assertThatThrownBy(() -> handler.on(new WorkoutSessionCompleted(1L, 10L, endedAt)))
                .isInstanceOf(IllegalStateException.class);
        verify(service).judgeAfterWorkout(1L, endedAt);
    }
}
