package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.growth.application.GrowthService;
import com.ssafy.kkugi.domain.growth.model.GrowthRecordRepository;
import com.ssafy.kkugi.domain.growth.model.WeeklyJudgmentRepository;
import com.ssafy.kkugi.domain.workout.application.WorkoutSessionService;
import com.ssafy.kkugi.domain.workout.application.WorkoutSessionStoreResult;
import com.ssafy.kkugi.domain.workout.model.BodyPart;
import com.ssafy.kkugi.domain.workout.model.Equipment;
import com.ssafy.kkugi.domain.workout.model.Exercise;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordType;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordingPolicy;
import com.ssafy.kkugi.domain.workout.model.ExerciseRepository;
import com.ssafy.kkugi.domain.workout.model.ExerciseWeightType;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordData;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordSetStatus;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordValues;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

// 플랜 S15P31E101-259 T18, 플랜 리뷰 F1. 운동 저장부터 커밋 뒤 Coaching 판정, 그 커밋 뒤 Growth 반영까지 실제 빈으로 이어진다.
// 테스트를 트랜잭션으로 감싸지 않는다. 판정 Writer가 끝난 Workout 트랜잭션에 참여하면 판정 행과 이벤트가 사라지므로 이 테스트가 실패한다.
// Workout 저장은 실제 한국 시간 시계를 쓰므로, 이번 주(실행 시점)에 끝난 운동을 저장한다. 만든 행은 끝나고 지운다.
// 주간 달성이 운동 마일스톤 뱃지 지급까지 이어지므로 뱃지 정의를 함께 넣는다(S15P31E101-451).
@org.springframework.test.context.jdbc.Sql("/growth/badge-definitions.sql")
@SpringBootTest
class WeeklyWorkoutJudgmentGrowthTest {

    private static final long MEMBER = 990_101L;

    @Autowired private WorkoutSessionService workoutSessionService;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @Autowired private WeeklyWorkoutGoalService goalService;
    @Autowired private GrowthService growthService;
    @Autowired private GrowthRecordRepository growthRecordRepository;
    @Autowired private WeeklyJudgmentRepository growthWeeklyJudgmentRepository;
    @Autowired private ExerciseRepository exercises;
    @Autowired private JdbcTemplate jdbc;

    @AfterEach
    void cleanUp() {
        // 남은 전달이 정리 뒤에 행을 다시 만들지 않게 실행기가 빌 때까지 기다린다
        EventExecutorIdle.waitFor(eventExecutor);
        jdbc.update(
                "delete from event_publication where handler_id = ?",
                "growth.streak-on-weekly-workout-goal-judged");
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
        jdbc.update("delete from exercise where source_id = 'g259'");
        for (String table :
                List.of(
                        "weekly_workout_judgment",
                        "weekly_workout_goal",
                        "member_badge",
                        "growth_weekly_judgment",
                        "growth_record",
                        "growth_member_lock")) {
            jdbc.update("delete from " + table + " where member_id = ?", MEMBER);
        }
    }

    @Test
    void streakUpdated() {
        LocalDateTime ended =
                LocalDateTime.now(WorkoutRecordData.SEOUL).truncatedTo(ChronoUnit.SECONDS);
        LocalDate week =
                ended.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        growthService.start(MEMBER, week);
        // 처음 정한 주는 목표 1회다. 아직 운동이 없으니 판정하지 않는다
        goalService.set(MEMBER, 3);
        assertThat(judgmentRows()).isEmpty();
        UUID uuid = UUID.randomUUID();

        assertThat(workoutSessionService.store(MEMBER, uuid, oneWorkout(ended)).status())
                .isEqualTo(WorkoutSessionStoreResult.Status.CREATED);
        // 같은 기록 재전송은 아무것도 바꾸지 않는다
        assertThat(workoutSessionService.store(MEMBER, uuid, oneWorkout(ended)).status())
                .isEqualTo(WorkoutSessionStoreResult.Status.REPLAY);

        EventExecutorIdle.waitFor(eventExecutor);
        assertThat(judgmentRows())
                .singleElement()
                .satisfies(
                        row -> {
                            assertThat(row.get("week_start_date").toString())
                                    .isEqualTo(week.toString());
                            assertThat(row.get("is_achieved")).isEqualTo(true);
                        });
        assertThat(growthWeeklyJudgmentRepository.findAllByMemberIdOrderByWeekStartDateAsc(MEMBER))
                .singleElement()
                .satisfies(j -> assertThat(j.isAchieved()).isTrue());
        assertThat(growthRecordRepository.findByMemberId(MEMBER))
                .get()
                .satisfies(r -> assertThat(r.getWorkoutStreak().getCurrent()).isEqualTo(1));
    }

    private List<Map<String, Object>> judgmentRows() {
        return jdbc.queryForList(
                "select week_start_date, is_achieved from weekly_workout_judgment where member_id = ?",
                MEMBER);
    }

    private WorkoutRecordData oneWorkout(LocalDateTime ended) {
        long exerciseId =
                exercises.findAll().stream()
                        .filter(e -> "g259".equals(e.getSourceId()))
                        .findFirst()
                        .orElseGet(
                                () ->
                                        exercises.saveAndFlush(
                                                new Exercise(
                                                        "g259",
                                                        "벤치프레스",
                                                        "Bench",
                                                        BodyPart.CHEST,
                                                        Equipment.BARBELL,
                                                        false,
                                                        new ExerciseRecordingPolicy(
                                                                ExerciseRecordType.WEIGHT_REPS,
                                                                ExerciseWeightType.EXTERNAL))))
                        .getId();
        var values = new WorkoutRecordValues(new BigDecimal("40"), 10, null);
        var set =
                new WorkoutRecordData.SetData(
                        1, null, values, values, WorkoutRecordSetStatus.COMPLETED, ended);
        var exercise =
                new WorkoutRecordData.ExerciseData(
                        1,
                        null,
                        exerciseId,
                        "벤치프레스",
                        ExerciseRecordType.WEIGHT_REPS,
                        ExerciseWeightType.EXTERNAL,
                        90,
                        false,
                        List.of(set));
        return new WorkoutRecordData(
                null, null, null, null, ended, ended, List.of(), List.of(exercise));
    }
}
