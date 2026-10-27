package com.ssafy.kkugi.domain.workout.application;

import static com.ssafy.kkugi.domain.workout.WorkoutRecordFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.workout.event.WorkoutSessionCompleted;
import com.ssafy.kkugi.domain.workout.model.*;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.event.TransactionalEventListener;

// 플랜 S15P31E101-259 T6. 새로 저장했을 때만 커밋 뒤 WorkoutSessionCompleted가 한 번 나간다. 재전송·내용 충돌은 발행하지 않는다(D2,
// W08).
// 테스트를 트랜잭션으로 감싸지 않아 커밋 뒤 이벤트가 전달된다. 만든 행은 끝나고 지운다.
@SpringBootTest
class WorkoutSessionServiceTest {

    private static final long MEMBER = 980_001L;
    private static final List<WorkoutSessionCompleted> COMMITTED = new CopyOnWriteArrayList<>();

    @TestConfiguration
    static class CommittedEvents {
        @Bean
        Object committedWorkoutEvents() {
            return new Object() {
                @TransactionalEventListener
                public void on(WorkoutSessionCompleted event) {
                    COMMITTED.add(event);
                }
            };
        }
    }

    @Autowired private WorkoutSessionService service;
    @Autowired private ExerciseRepository exercises;
    @Autowired private JdbcTemplate jdbc;

    private long exerciseId;

    @BeforeEach
    void setUp() {
        COMMITTED.clear();
        exerciseId =
                exercises
                        .saveAndFlush(
                                new Exercise(
                                        "e259",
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
        jdbc.update("delete from exercise where source_id = 'e259'");
    }

    @Test
    void publishesCompletedOnCreateOnly() {
        UUID uuid = UUID.randomUUID();

        var created = service.store(MEMBER, uuid, data(exerciseId));
        assertThat(created.status()).isEqualTo(WorkoutSessionStoreResult.Status.CREATED);
        assertThat(COMMITTED)
                .containsExactly(new WorkoutSessionCompleted(MEMBER, created.sessionId(), END));

        assertThat(service.store(MEMBER, uuid, data(exerciseId)).status())
                .isEqualTo(WorkoutSessionStoreResult.Status.REPLAY);
        assertThat(service.store(MEMBER, uuid, dataWithChangedTarget(exerciseId)).status())
                .isEqualTo(WorkoutSessionStoreResult.Status.CONTENT_CONFLICT);
        assertThat(COMMITTED).hasSize(1);
    }
}
