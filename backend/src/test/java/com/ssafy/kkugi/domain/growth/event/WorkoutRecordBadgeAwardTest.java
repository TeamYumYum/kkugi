package com.ssafy.kkugi.domain.growth.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.workout.model.BodyPart;
import com.ssafy.kkugi.domain.workout.model.Equipment;
import com.ssafy.kkugi.domain.workout.model.Exercise;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordType;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordingPolicy;
import com.ssafy.kkugi.domain.workout.model.ExerciseRepository;
import com.ssafy.kkugi.domain.workout.model.ExerciseWeightType;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 운동 업로드가 커밋되면 Growth 핸들러가 뱃지를 지급하는지 업로드 API부터 끝까지 본다. 플랜 S15P31E101-790 T8(핸들러 부분).
 *
 * <p>응답의 {@code newBadges}와 Coaching 수신은 저장 컨트롤러와 Workout 쪽 테스트가 본다.
 */
class WorkoutRecordBadgeAwardTest extends RecordBadgeAwardTestSupport {
    private static final long MEMBER = 790_303L;
    private static final String EXERCISE_SOURCE = "t790-bench";

    @Autowired private ExerciseRepository catalog;

    @Override
    long member() {
        return MEMBER;
    }

    @Override
    void cleanMore() {
        jdbc.update("delete from personal_record where member_id = ?", MEMBER);
        jdbc.update(
                "delete from workout_record_set where record_exercise_id in (select e.id"
                        + " from workout_record_exercise e join workout_record r on r.id ="
                        + " e.record_id join workout_session s on s.id = r.session_id"
                        + " where s.member_id = ?)",
                MEMBER);
        jdbc.update(
                "delete from workout_record_exercise where record_id in (select r.id from"
                        + " workout_record r join workout_session s on s.id = r.session_id"
                        + " where s.member_id = ?)",
                MEMBER);
        jdbc.update(
                "delete from workout_record where session_id in (select id from"
                        + " workout_session where member_id = ?)",
                MEMBER);
        jdbc.update("delete from workout_session where member_id = ?", MEMBER);
        jdbc.update("delete from exercise where source_id = ?", EXERCISE_SOURCE);
    }

    // T8(핸들러 부분). 첫 운동 업로드로 누적 볼륨 1,000kg을 넘기면 핸들러가 1,000kg 뱃지를 준다
    @Test
    void 운동_업로드로_누적_볼륨_1000kg을_넘기면_핸들러가_뱃지를_준다() throws Exception {
        long exerciseId = exercise();

        // 100kg을 10회 한 세트이므로 볼륨은 1,000kg이다
        perform(post("/api/v1/workout-sessions"), json(freeWorkout(exerciseId, 100, 10)))
                .andExpect(status().isCreated());
        awaitHandlers();

        assertThat(publications())
                .singleElement()
                .satisfies(
                        row -> {
                            assertThat(row.handlerId()).isEqualTo(ON_WORKOUT_COMPLETED);
                            assertThat(row.processed()).isTrue();
                        });
        // 저장 컨트롤러의 지급을 막아 두었으므로 두 뱃지 모두 핸들러가 준 것이다
        assertThat(earnedCodes()).containsExactly(WORKOUT_FIRST, VOLUME_1000);
        verify(badgeNotifier, times(1))
                .notifyAwarded(eq(MEMBER), eq(badgeId(VOLUME_1000)), anyString());
    }

    private long exercise() {
        return catalog.saveAndFlush(
                        new Exercise(
                                EXERCISE_SOURCE,
                                EXERCISE_SOURCE,
                                EXERCISE_SOURCE,
                                BodyPart.CHEST,
                                Equipment.BARBELL,
                                true,
                                new ExerciseRecordingPolicy(
                                        ExerciseRecordType.WEIGHT_REPS,
                                        ExerciseWeightType.EXTERNAL)))
                .getId();
    }

    /** 출처 없는 자유 운동이다. 시작 구성이 비어 있고 완료한 세트 하나만 있다 */
    private static Map<String, Object> freeWorkout(long exerciseId, int weightKg, int reps) {
        var set = new HashMap<String, Object>();
        set.put("setNo", 1);
        set.put("originStartSetNo", null);
        set.put("target", Map.of("weightKg", weightKg, "reps", reps));
        set.put("actual", Map.of("weightKg", weightKg, "reps", reps));
        set.put("status", "COMPLETED");
        set.put("completedAt", "2026-10-20T18:30:00+09:00");
        var exercise = new HashMap<String, Object>();
        exercise.put("sortOrder", 1);
        exercise.put("originStartOrder", null);
        exercise.put("exerciseId", exerciseId);
        exercise.put("exerciseName", "벤치프레스");
        exercise.put("recordType", "WEIGHT_REPS");
        exercise.put("weightType", "EXTERNAL");
        exercise.put("restSeconds", 90);
        exercise.put("skipped", false);
        exercise.put("sets", List.of(set));
        var body = new HashMap<String, Object>();
        body.put("clientUuid", UUID.randomUUID().toString());
        body.put("startedAt", "2026-10-20T18:00:00+09:00");
        body.put("endedAt", "2026-10-20T19:00:00+09:00");
        body.put("startExercises", List.of());
        body.put("performedExercises", List.of(exercise));
        return body;
    }
}
