package com.ssafy.kkugi.domain.workout.application;

import static com.ssafy.kkugi.domain.workout.WorkoutRecordFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.coaching.application.WeeklyWorkoutJudgmentService;
import com.ssafy.kkugi.domain.workout.model.*;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

// 플랜 S15P31E101-790 T8의 Coaching 부분. 발행을 DurableEventPublisher로 바꾼 뒤에도 운동을 처음 저장하면
// Coaching의 WorkoutSessionCompletedHandler가 커밋 뒤에 한 번 받는다. 핸들러는 실제 빈이고, 핸들러가 부르는 판정 서비스만
// 대역으로 바꿔 받은 횟수를 센다. 재전송은 다시 전달하지 않는다.
// 테스트를 트랜잭션으로 감싸지 않아 커밋 뒤 이벤트가 전달된다. 만든 행은 끝나고 지운다.
@SpringBootTest
class WorkoutSessionCompletedDeliveryTest {

    private static final long MEMBER = 980_790L;
    private static final String SOURCE_ID = "e790";

    @Autowired private WorkoutSessionService service;
    @Autowired private ExerciseRepository exercises;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @Autowired private JdbcTemplate jdbc;
    @MockitoBean private WeeklyWorkoutJudgmentService judgmentService;

    private long exerciseId;

    @BeforeEach
    void setUp() {
        exerciseId =
                exercises
                        .saveAndFlush(
                                new Exercise(
                                        SOURCE_ID,
                                        "벤치프레스",
                                        "Bench",
                                        BodyPart.CHEST,
                                        Equipment.BARBELL,
                                        false,
                                        new ExerciseRecordingPolicy(
                                                ExerciseRecordType.WEIGHT_REPS,
                                                ExerciseWeightType.EXTERNAL)))
                        .getId();
    }

    @AfterEach
    void cleanUp() {
        EventExecutorIdle.waitFor(eventExecutor);
        String sessions = "select id from workout_session where member_id = " + MEMBER;
        String records = "select id from workout_record where session_id in (" + sessions + ")";
        jdbc.update(
                "delete from workout_record_set where record_exercise_id in"
                        + " (select id from workout_record_exercise where record_id in ("
                        + records
                        + "))");
        jdbc.update("delete from workout_record_exercise where record_id in (" + records + ")");
        jdbc.update("delete from workout_record where session_id in (" + sessions + ")");
        jdbc.update("delete from workout_session where member_id = " + MEMBER);
        jdbc.update("delete from exercise where source_id = '" + SOURCE_ID + "'");
    }

    @Test
    void coachingHandlerReceivesCompletedOnceAfterCommit() {
        UUID uuid = UUID.randomUUID();

        var created = service.store(MEMBER, uuid, data(exerciseId));
        assertThat(created.status()).isEqualTo(WorkoutSessionStoreResult.Status.CREATED);
        verify(judgmentService, timeout(10_000)).judgeAfterWorkout(MEMBER, END);

        assertThat(service.store(MEMBER, uuid, data(exerciseId)).status())
                .isEqualTo(WorkoutSessionStoreResult.Status.REPLAY);
        EventExecutorIdle.waitFor(eventExecutor);

        verify(judgmentService, times(1)).judgeAfterWorkout(eq(MEMBER), any());
    }
}
