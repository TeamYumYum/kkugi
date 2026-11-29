package com.ssafy.kkugi.global.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoal;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoalRepository;
import com.ssafy.kkugi.domain.workout.WorkoutRecordFixtures;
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
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.LongStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

// 플랜 S15P31E101-156 T2. 목표를 달성하는 운동 저장은 커밋 뒤 판정(Coaching)이 새 트랜잭션으로 커밋하고, 그 커밋 뒤 스트릭 반영(Growth)이 또
// 새
// 트랜잭션을 연다. 요청 하나가 연결을 최대 3개 겹쳐 쥐므로 풀(10개)보다 훨씬 적은 동시 저장에서도 막힐 수 있다. 이번 주 목표 1회인 회원들이 동시에 첫 운동을
// 저장해도 주간 판정과 Growth 주간 판정 기록이 모두 남는지 본다. 연결 대기는 OnboardingConcurrencyTest와 같은 이유로 3초다.
@SpringBootTest(properties = "spring.datasource.hikari.connection-timeout=3000")
class WorkoutJudgmentConcurrencyTest {

    private static final int CONCURRENT = 8;
    private static final List<Long> MEMBERS =
            LongStream.rangeClosed(970_101L, 970_100L + CONCURRENT).boxed().toList();

    @Autowired private WorkoutSessionService workoutSessionService;
    @Autowired private WeeklyWorkoutGoalRepository goals;
    @Autowired private ExerciseRepository exercises;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;

    private long exerciseId;
    private LocalDateTime endedAt;

    @BeforeEach
    void setUp() {
        exerciseId =
                exercises
                        .saveAndFlush(
                                new Exercise(
                                        "e156",
                                        "벤치프레스",
                                        "Bench",
                                        BodyPart.CHEST,
                                        Equipment.BARBELL,
                                        false,
                                        new ExerciseRecordingPolicy(
                                                ExerciseRecordType.WEIGHT_REPS,
                                                ExerciseWeightType.EXTERNAL)))
                        .getId();
        // 판정은 종료 시각이 속한 주를 본다. 서버 최초 저장 시각도 같은 주여야 인정되므로 지금 바로 끝난 운동으로 둔다
        endedAt = LocalDateTime.now(ZoneId.of("Asia/Seoul")).truncatedTo(ChronoUnit.SECONDS);
        LocalDate weekStart =
                endedAt.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        for (Long member : MEMBERS) {
            goals.save(WeeklyWorkoutGoal.firstWeek(member, weekStart));
        }
    }

    @AfterEach
    void cleanUp() {
        // 남은 전달이 정리 뒤에 행을 다시 만들지 않게 실행기가 빌 때까지 기다린다
        EventExecutorIdle.waitFor(eventExecutor);
        jdbc.update(
                "delete from event_publication where handler_id = ?",
                "growth.streak-on-weekly-workout-goal-judged");
        String members = String.join(",", MEMBERS.stream().map(String::valueOf).toList());
        String sessions = "select id from workout_session where member_id in (" + members + ")";
        String records = "select id from workout_record where session_id in (" + sessions + ")";
        jdbc.update(
                "delete from workout_record_set where record_exercise_id in"
                        + " (select id from workout_record_exercise where record_id in ("
                        + records
                        + "))");
        jdbc.update("delete from workout_record_exercise where record_id in (" + records + ")");
        jdbc.update("delete from workout_record where session_id in (" + sessions + ")");
        jdbc.update("delete from workout_session where member_id in (" + members + ")");
        jdbc.update("delete from weekly_workout_judgment where member_id in (" + members + ")");
        jdbc.update("delete from weekly_workout_goal where member_id in (" + members + ")");
        jdbc.update("delete from growth_weekly_judgment where member_id in (" + members + ")");
        jdbc.update("delete from growth_member_lock where member_id in (" + members + ")");
        jdbc.update("delete from exercise where source_id = 'e156'");
    }

    @Test
    void 목표를_달성하는_동시_운동_저장도_판정과_스트릭이_모두_남는다() throws Exception {
        WorkoutRecordData data = workoutEndedAt(endedAt);

        CyclicBarrier start = new CyclicBarrier(CONCURRENT);
        List<Future<WorkoutSessionStoreResult>> calls = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(CONCURRENT)) {
            for (Long member : MEMBERS) {
                calls.add(
                        pool.submit(
                                () -> {
                                    start.await(10, TimeUnit.SECONDS);
                                    return workoutSessionService.store(
                                            member, UUID.randomUUID(), data);
                                }));
            }
            for (Future<WorkoutSessionStoreResult> call : calls) {
                assertThat(call.get(60, TimeUnit.SECONDS).status())
                        .isEqualTo(WorkoutSessionStoreResult.Status.CREATED);
            }
        }

        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(
                        () -> {
                            assertThat(countOf("weekly_workout_judgment")).isEqualTo(CONCURRENT);
                            assertThat(countOf("growth_weekly_judgment")).isEqualTo(CONCURRENT);
                        });
    }

    private int countOf(String table) {
        String members = String.join(",", MEMBERS.stream().map(String::valueOf).toList());
        return jdbc.queryForObject(
                "select count(distinct member_id) from "
                        + table
                        + " where member_id in ("
                        + members
                        + ")",
                Integer.class);
    }

    /** 세트 하나를 모두 마친, 방금 끝난 운동. 완료 세트 비율이 인정 기준을 넘는다. */
    private WorkoutRecordData workoutEndedAt(LocalDateTime end) {
        LocalDateTime begin = end.minusSeconds(2);
        var done =
                new WorkoutRecordData.SetData(
                        1,
                        1,
                        WorkoutRecordFixtures.weight("60", 8),
                        WorkoutRecordFixtures.weight("55", 7),
                        WorkoutRecordSetStatus.COMPLETED,
                        end.minusSeconds(1));
        return WorkoutRecordFixtures.change(
                WorkoutRecordFixtures.data(exerciseId),
                begin,
                end,
                List.of(WorkoutRecordFixtures.exercise(exerciseId, 1, List.of(done), false)));
    }
}
