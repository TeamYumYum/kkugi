package com.ssafy.kkugi.domain.coaching.event;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.coaching.application.WeeklyWorkoutJudgmentService;
import com.ssafy.kkugi.domain.workout.event.WorkoutSessionCompleted;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

// 플랜 S15P31E101-259 D9, 리뷰 R1 F2·R2 F3. 운동 저장 뒤 판정이 실패해도 예외가 밖으로 나가지 않는다.
// 나가면 커밋 뒤 콜백의 예외가 업로드 요청까지 올라가, 이미 저장된 운동이 500으로 응답된다. 그 주는 주 마감이 다시 센다.
class WorkoutSessionCompletedHandlerTest {

    private final WeeklyWorkoutJudgmentService service = mock(WeeklyWorkoutJudgmentService.class);
    private final WorkoutSessionCompletedHandler handler =
            new WorkoutSessionCompletedHandler(service);

    @Test
    void judgmentFailureIsLoggedOnly() {
        LocalDateTime endedAt = LocalDateTime.of(2026, 10, 28, 19, 0);
        doThrow(new IllegalStateException("DB 오류"))
                .when(service)
                .judgeAfterWorkout(anyLong(), any());

        assertThatCode(() -> handler.on(new WorkoutSessionCompleted(1L, 10L, endedAt)))
                .doesNotThrowAnyException();
        verify(service).judgeAfterWorkout(1L, endedAt);
    }
}
