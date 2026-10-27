package com.ssafy.kkugi.domain.workout;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.workout.application.RoutineCommand;
import com.ssafy.kkugi.domain.workout.application.RoutineQueryService;
import com.ssafy.kkugi.domain.workout.application.RoutineService;
import com.ssafy.kkugi.domain.workout.application.WorkoutMemberDataEraser;
import com.ssafy.kkugi.domain.workout.application.WorkoutRecordQueryService;
import com.ssafy.kkugi.domain.workout.application.WorkoutScheduleQueryService;
import com.ssafy.kkugi.domain.workout.application.WorkoutScheduleService;
import com.ssafy.kkugi.domain.workout.application.WorkoutSessionService;
import com.ssafy.kkugi.domain.workout.application.WorkoutSessionStoreResult;
import com.ssafy.kkugi.domain.workout.model.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 탈퇴 삭제 테스트의 공통 전제(플랜 S15P31E101-284 3장). 회원 A와 B가 같은 구조의 운동 데이터를 가진다. 루틴 두 개(하나는 종목 2개·세트 목표 2개씩),
 * 미완료 일정, 완료 연결 일정, 루틴이 분리된 완료 일정, 자유 운동 세션, 삭제 표식 세션이다. 테이블 전체를 지우지 않고 이 두 회원의 행만 다룬다.
 */
@SpringBootTest
public abstract class WorkoutWithdrawalFixtures {
    public static final long MEMBER_A = 284_001L;
    public static final long MEMBER_B = 284_002L;
    public static final LocalDate RECORD_DATE = WorkoutRecordFixtures.END.toLocalDate();
    public static final LocalDate RECORD_WEEK = LocalDate.of(2026, 10, 19);
    public static final List<String> TABLES =
            List.of(
                    "routine_schedule",
                    "workout_record_set",
                    "workout_record_exercise",
                    "workout_record",
                    "workout_session",
                    "routine_set_target",
                    "routine_exercise",
                    "routine");

    private static final AtomicInteger SOURCE = new AtomicInteger();

    /** 회원 기준으로 각 테이블의 행을 센다. 하위 테이블은 부모를 거쳐 회원에 닿는다. */
    private static final Map<String, String> OWNED_COUNT =
            Map.of(
                    "routine_schedule",
                    "select count(*) from routine_schedule where member_id = ?",
                    "workout_session",
                    "select count(*) from workout_session where member_id = ?",
                    "workout_record",
                    "select count(*) from workout_record r join workout_session s on r.session_id = s.id"
                            + " where s.member_id = ?",
                    "workout_record_exercise",
                    "select count(*) from workout_record_exercise e join workout_record r on e.record_id = r.id"
                            + " join workout_session s on r.session_id = s.id where s.member_id = ?",
                    "workout_record_set",
                    "select count(*) from workout_record_set st join workout_record_exercise e"
                            + " on st.record_exercise_id = e.id join workout_record r on e.record_id = r.id"
                            + " join workout_session s on r.session_id = s.id where s.member_id = ?",
                    "routine",
                    "select count(*) from routine where member_id = ?",
                    "routine_exercise",
                    "select count(*) from routine_exercise e join routine r on e.routine_id = r.id"
                            + " where r.member_id = ?",
                    "routine_set_target",
                    "select count(*) from routine_set_target t join routine_exercise e"
                            + " on t.routine_exercise_id = e.id join routine r on e.routine_id = r.id"
                            + " where r.member_id = ?");

    @Autowired protected WorkoutMemberDataEraser eraser;
    @Autowired protected RoutineService routineService;
    @Autowired protected RoutineQueryService routineQueries;
    @Autowired protected WorkoutScheduleService scheduleService;
    @Autowired protected WorkoutScheduleQueryService scheduleQueries;
    @Autowired protected WorkoutSessionService sessionService;
    @Autowired protected WorkoutRecordQueryService recordQueries;
    @Autowired protected ExerciseRepository exercises;
    @Autowired protected JdbcTemplate jdbc;

    protected String exerciseSource;
    protected long exerciseId;
    protected LocalDate today;

    @BeforeEach
    void seedWithdrawalData() {
        clearMembers();
        today = LocalDate.now(WorkoutRecordData.SEOUL);
        exerciseSource = "w284-" + SOURCE.incrementAndGet();
        exerciseId =
                exercises
                        .saveAndFlush(
                                new Exercise(
                                        exerciseSource,
                                        "벤치",
                                        "Bench",
                                        BodyPart.CHEST,
                                        Equipment.BARBELL,
                                        true,
                                        new ExerciseRecordingPolicy(
                                                ExerciseRecordType.WEIGHT_REPS,
                                                ExerciseWeightType.EXTERNAL)))
                        .getId();
        seed(MEMBER_A);
        seed(MEMBER_B);
    }

    @AfterEach
    void clearWithdrawalData() {
        clearMembers();
        if (exerciseSource != null) {
            jdbc.update("delete from exercise where source_id = ?", exerciseSource);
        }
    }

    private void clearMembers() {
        eraser.erase(MEMBER_A);
        eraser.erase(MEMBER_B);
    }

    private void seed(long member) {
        long kept = routineService.create(member, routine("상체", 2)).getId();
        long detached = routineService.create(member, routine("하체", 1)).getId();

        scheduleService.create(member, kept, today);
        var completed = scheduleService.create(member, kept, today);
        store(member, scheduled(completed, kept));
        var detachedSchedule = scheduleService.create(member, detached, today);
        store(member, scheduled(detachedSchedule, detached));
        routineService.delete(member, detached);

        store(member, free());
        var deleted = UUID.randomUUID();
        store(member, deleted, free());
        sessionService.delete(member, deleted);
    }

    private RoutineCommand routine(String name, int exerciseCount) {
        var goals =
                List.of(
                        new Routine.GoalInput(new BigDecimal("60"), 8, null),
                        new Routine.GoalInput(new BigDecimal("70"), 6, null));
        return new RoutineCommand(
                name,
                java.util.stream.IntStream.range(0, exerciseCount)
                        .mapToObj(i -> new Routine.ExerciseInput(null, exerciseId, 90, goals))
                        .toList());
    }

    private WorkoutRecordData scheduled(WorkoutSchedule schedule, long routineId) {
        var base = WorkoutRecordFixtures.data(exerciseId);
        return new WorkoutRecordData(
                routineId,
                schedule.getId(),
                schedule.getScheduledDate(),
                "시작 당시 루틴",
                base.startedAt(),
                base.endedAt(),
                base.startComposition(),
                base.performedComposition());
    }

    private WorkoutRecordData free() {
        var base = WorkoutRecordFixtures.data(exerciseId);
        return new WorkoutRecordData(
                null,
                null,
                null,
                null,
                base.startedAt(),
                base.endedAt(),
                base.startComposition(),
                base.performedComposition());
    }

    private void store(long member, WorkoutRecordData data) {
        store(member, UUID.randomUUID(), data);
    }

    private void store(long member, UUID uuid, WorkoutRecordData data) {
        assertThat(sessionService.store(member, uuid, data).status())
                .isEqualTo(WorkoutSessionStoreResult.Status.CREATED);
    }

    /** 회원에 속한 행 수를 테이블마다 센다. */
    protected Map<String, Long> owned(long member) {
        var counts = new LinkedHashMap<String, Long>();
        for (var table : TABLES) {
            counts.put(table, jdbc.queryForObject(OWNED_COUNT.get(table), Long.class, member));
        }
        return counts;
    }

    /** 테이블마다 전체 행 수를 센다. 부모를 잃은 하위 행이 남았는지 보려고 쓴다. */
    protected Map<String, Long> totals() {
        var counts = new LinkedHashMap<String, Long>();
        for (var table : TABLES) {
            counts.put(table, jdbc.queryForObject("select count(*) from " + table, Long.class));
        }
        return counts;
    }

    protected long exerciseCount() {
        return jdbc.queryForObject("select count(*) from exercise", Long.class);
    }

    /** 이 회원의 데이터가 여덟 테이블에서 모두 사라졌고, 부모를 잃은 하위 행도 없다. */
    protected void assertErased(
            long member, Map<String, Long> ownedBefore, Map<String, Long> totalsBefore) {
        assertThat(owned(member))
                .allSatisfy((table, count) -> assertThat(count).as(table).isZero());
        var totalsAfter = totals();
        for (var table : TABLES) {
            assertThat(totalsAfter.get(table))
                    .as(table)
                    .isEqualTo(totalsBefore.get(table) - ownedBefore.get(table));
        }
    }

    /** 공통 전제가 기대한 모양으로 만들어졌다. 모든 테이블에 이 회원의 행이 있다. */
    protected void assertSeeded(long member) {
        var counts = owned(member);
        assertThat(counts).allSatisfy((table, count) -> assertThat(count).as(table).isPositive());
        assertThat(counts.get("routine_schedule")).isEqualTo(3);
        assertThat(counts.get("workout_session")).isEqualTo(4);
        assertThat(counts.get("workout_record")).isEqualTo(3);
        assertThat(counts.get("routine")).isEqualTo(1);
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from workout_session where member_id = ? and deleted_at is not null",
                                Long.class,
                                member))
                .isEqualTo(1);
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from routine_schedule where member_id = ? and routine_id is null",
                                Long.class,
                                member))
                .isEqualTo(1);
    }
}
