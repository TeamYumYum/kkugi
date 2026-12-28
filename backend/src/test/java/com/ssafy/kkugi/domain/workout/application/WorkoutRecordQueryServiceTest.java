package com.ssafy.kkugi.domain.workout.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.workout.model.*;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.event.DurableEventPublisher;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;

/** 기록·종목·세트 수가 늘어도 조회 쿼리 수가 고정이어야 한다(플랜 T16·T17). */
@SpringBootTest
class WorkoutRecordQueryServiceTest {
    private static final long OWNER = 101011L;
    private static final LocalDate DAY = LocalDate.of(2025, 3, 21);
    @Autowired WorkoutRecordQueryService queries;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @Autowired WorkoutSessionService sessions;
    @Autowired WorkoutSessionRepository sessionRepository;
    @Autowired WorkoutMemberLockRepository memberLockRepository;
    @Autowired WorkoutMemberLocks memberLocks;
    @MockitoSpyBean PersonalRecordRepository personalRecords;
    @Autowired WorkoutScheduleRepository scheduleRepository;
    @Autowired DurableEventPublisher events;
    @Autowired TransactionTemplate transactionTemplate;
    @Autowired ExerciseRepository catalog;
    @Autowired EntityManagerFactory emf;
    @Autowired JdbcTemplate jdbc;
    private Statistics statistics;
    private boolean statisticsEnabled;
    private long exerciseId;

    @BeforeEach
    void setup() {
        statistics = emf.unwrap(SessionFactory.class).getStatistics();
        statisticsEnabled = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        exerciseId =
                catalog.saveAndFlush(
                                new Exercise(
                                        "q101",
                                        "q101",
                                        "q101",
                                        BodyPart.CHEST,
                                        Equipment.BARBELL,
                                        true,
                                        new ExerciseRecordingPolicy(
                                                ExerciseRecordType.WEIGHT_REPS,
                                                ExerciseWeightType.EXTERNAL)))
                        .getId();
    }

    @AfterEach
    void cleanup() {
        statistics.setStatisticsEnabled(statisticsEnabled);
        jdbc.update("delete from personal_record where member_id = ?", OWNER);
        jdbc.update("delete from workout_record_set");
        jdbc.update("delete from workout_record_exercise");
        jdbc.update("delete from workout_record");
        jdbc.update("delete from workout_session");
        jdbc.update("delete from exercise where source_id like 'q101%'");
    }

    @Test
    void listUsesSingleQuery() {
        for (int hour = 6; hour < 9; hour++) store(DAY.atTime(hour, 0));
        EventExecutorIdle.waitFor(eventExecutor);
        statistics.clear();
        List<WorkoutRecordSummary> summaries = queries.list(OWNER, DAY, DAY);
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(1);
        assertThat(summaries).hasSize(3).extracting(WorkoutRecordSummary::endedAt).isSorted();
    }

    // 플랜 S15P31E101-643 T6. 화면용 목록은 기록·종목 수와 관계없이 요약·수행 종목(JPA 2번)과 PR(JDBC 1번)의 세 쿼리다.
    // 기록이 없으면 요약 한 번이다. PR 조회는 JdbcTemplate이라 Hibernate 통계에 잡히지 않아 호출 횟수로 센다(리뷰 R1 F3)
    @Test
    void listItemsUseThreeQueries() {
        for (int hour = 6; hour < 9; hour++) store(DAY.atTime(hour, 0));
        EventExecutorIdle.waitFor(eventExecutor);
        statistics.clear();
        clearInvocations(personalRecords);
        List<WorkoutRecordListItem> items = queries.listItems(OWNER, DAY, DAY);
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(2);
        verify(personalRecords, times(1))
                .findRecordsOfSessions(eq(OWNER), argThat(ids -> ids.size() == 3));
        assertThat(items).hasSize(3).allSatisfy(i -> assertThat(i.exerciseCount()).isEqualTo(1));

        statistics.clear();
        clearInvocations(personalRecords);
        assertThat(queries.listItems(OWNER, DAY.minusDays(1), DAY.minusDays(1))).isEmpty();
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(1);
        verify(personalRecords, never()).findRecordsOfSessions(anyLong(), any());
    }

    @Test
    void detailUsesTwoQueries() {
        WorkoutRecordData data = store(DAY.atTime(6, 0));
        long id = queries.list(OWNER, DAY, DAY).getFirst().sessionId();
        EventExecutorIdle.waitFor(eventExecutor);
        statistics.clear();
        WorkoutSession session = queries.get(OWNER, id);
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(2);
        assertThat(session.content()).isEqualTo(data);
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(2);
    }

    // 플랜 S15P31E101-384 T10. 종목 수와 기록 수가 늘어도 쿼리는 후보 1회와 세트 1회다
    @Test
    void recentByExerciseUsesTwoQueries() {
        List<Long> ids = new ArrayList<>(List.of(exerciseId));
        for (int i = 1; i <= 4; i++) {
            ids.add(
                    catalog.saveAndFlush(
                                    new Exercise(
                                            "q101-" + i,
                                            "q101-" + i,
                                            "q101-" + i,
                                            BodyPart.CHEST,
                                            Equipment.BARBELL,
                                            true,
                                            new ExerciseRecordingPolicy(
                                                    ExerciseRecordType.WEIGHT_REPS,
                                                    ExerciseWeightType.EXTERNAL)))
                            .getId());
        }
        for (int day = 0; day < 3; day++) {
            LocalDateTime at = DAY.minusDays(day).atTime(9, 0);
            var performed = new ArrayList<WorkoutRecordData.ExerciseData>();
            for (int i = 0; i < ids.size(); i++) {
                performed.add(
                        new WorkoutRecordData.ExerciseData(
                                i + 1,
                                null,
                                ids.get(i),
                                "종목" + i,
                                ExerciseRecordType.WEIGHT_REPS,
                                ExerciseWeightType.EXTERNAL,
                                90,
                                false,
                                sets(
                                        at,
                                        WorkoutRecordSetStatus.COMPLETED,
                                        WorkoutRecordSetStatus.SKIPPED)));
            }
            storeRaw(OWNER, at, List.of(), performed);
        }
        EventExecutorIdle.waitFor(eventExecutor);

        statistics.clear();
        assertThat(queries.recentByExercise(OWNER, List.of(exerciseId))).hasSize(1);
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(2);

        statistics.clear();
        List<WorkoutRecentExercise> recent = queries.recentByExercise(OWNER, ids);
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(2);
        assertThat(recent)
                .extracting(r -> r.exercise().exerciseId())
                .containsExactlyElementsOf(ids);
        assertThat(recent).allSatisfy(r -> assertThat(r.startedAt()).isEqualTo(DAY.atTime(9, 0)));
        assertThat(recent).allSatisfy(r -> assertThat(r.exercise().sets()).hasSize(2));
    }

    // 플랜 S15P31E101-259 T5. 판정용 조회는 그 주에 끝난 본인의 삭제되지 않은 기록만, 세트 수는 실제 수행 구성 기준으로 준다(W06·W09)
    @Test
    void weeklyActivities() {
        LocalDate week = LocalDate.of(2025, 3, 17);
        LocalDateTime tuesday = week.plusDays(1).atTime(10, 0);
        LocalDateTime wednesday = week.plusDays(2).atTime(10, 0);
        // A: 시작 구성 3·4세트. 수행은 첫 종목 4세트(완료 2, 건너뜀 1, 남은 미완료 1), 둘째 종목은 세트 없이 건너뜀(시작 4세트를 더함),
        // 운동 중 추가했다가 세트 없이 건너뛴 종목(0). 시작 구성 세트는 세지 않는다. 전체 8, 완료 2
        long a =
                storeRaw(
                        OWNER,
                        tuesday,
                        List.of(
                                exerciseData(1, null, false, pending(3)),
                                exerciseData(2, null, false, pending(4))),
                        List.of(
                                exerciseData(
                                        1,
                                        1,
                                        false,
                                        sets(
                                                tuesday,
                                                WorkoutRecordSetStatus.COMPLETED,
                                                WorkoutRecordSetStatus.COMPLETED,
                                                WorkoutRecordSetStatus.SKIPPED,
                                                WorkoutRecordSetStatus.PENDING)),
                                exerciseData(2, 2, true, List.of()),
                                exerciseData(3, null, true, List.of())));
        // B: SKIPPED 세트가 있는 건너뛴 종목(3세트 중 완료 1)과 PENDING 세트가 남은 종목(2세트 중 완료 1). 전체 5, 완료 2
        long b =
                storeRaw(
                        OWNER,
                        wednesday,
                        List.of(),
                        List.of(
                                exerciseData(
                                        1,
                                        null,
                                        true,
                                        sets(
                                                wednesday,
                                                WorkoutRecordSetStatus.COMPLETED,
                                                WorkoutRecordSetStatus.SKIPPED,
                                                WorkoutRecordSetStatus.SKIPPED)),
                                exerciseData(
                                        2,
                                        null,
                                        false,
                                        sets(
                                                wednesday,
                                                WorkoutRecordSetStatus.COMPLETED,
                                                WorkoutRecordSetStatus.PENDING))));
        // 일요일 23:50 시작, 월요일 00:10 종료는 다음 주 쪽이다(W09)
        LocalDateTime sundayNight = week.plusDays(6).atTime(23, 50);
        LocalDateTime mondayEnd = sundayNight.plusMinutes(20);
        var crossing =
                new WorkoutRecordData(
                        null,
                        null,
                        null,
                        null,
                        sundayNight,
                        mondayEnd,
                        List.of(),
                        List.of(oneCompleted(mondayEnd)));
        assertThat(sessions.store(OWNER, UUID.randomUUID(), crossing).status())
                .isEqualTo(WorkoutSessionStoreResult.Status.CREATED);
        LocalDateTime lastWeek = week.minusDays(3).atTime(10, 0);
        storeRaw(OWNER, lastWeek, List.of(), List.of(oneCompleted(lastWeek)));
        storeRaw(OWNER + 1, tuesday, List.of(), List.of(oneCompleted(tuesday)));
        UUID deleted = UUID.randomUUID();
        sessions.store(
                OWNER,
                deleted,
                new WorkoutRecordData(
                        null,
                        null,
                        null,
                        null,
                        tuesday,
                        tuesday,
                        List.of(),
                        List.of(oneCompleted(tuesday))));
        sessions.delete(OWNER, deleted);

        EventExecutorIdle.waitFor(eventExecutor);
        statistics.clear();
        List<WeeklyWorkoutActivity> activities = queries.weeklyActivities(OWNER, week);
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(1);

        assertThat(activities)
                .extracting(
                        WeeklyWorkoutActivity::sessionId,
                        WeeklyWorkoutActivity::endedAt,
                        WeeklyWorkoutActivity::totalSets,
                        WeeklyWorkoutActivity::completedSets)
                .containsExactlyInAnyOrder(tuple(a, tuesday, 8, 2), tuple(b, wednesday, 5, 2));
        assertThat(activities).allSatisfy(x -> assertThat(x.firstSavedAt()).isNotNull());
        assertThat(queries.weeklyActivities(OWNER, week.plusWeeks(1)))
                .singleElement()
                .satisfies(x -> assertThat(x.endedAt()).isEqualTo(mondayEnd));
    }

    // 리뷰 R1 F1·R2 F4. 판정용 조회의 처음 저장 시각은 서비스의 한국 시간 시계 값이 그대로 DB에 저장된 것이다(JVM 시간대와 무관, W12·W14)
    @Test
    void firstSavedAtIsTheServiceSeoulClockValue() {
        LocalDate week = LocalDate.of(2025, 3, 17);
        LocalDateTime end = week.plusDays(1).atTime(10, 0);
        // 한국 시간 2025-03-19 10:30:00.123456 = UTC 01:30:00.123456. JVM이 UTC여도 한국 시각이 저장돼야 한다
        Clock fixed = Clock.fixed(Instant.parse("2025-03-19T01:30:00.123456Z"), ZoneOffset.UTC);
        var writer =
                new WorkoutSessionWriter(
                        memberLockRepository,
                        sessionRepository,
                        personalRecords,
                        scheduleRepository,
                        catalog,
                        events,
                        fixed);
        var data =
                new WorkoutRecordData(
                        null, null, null, null, end, end, List.of(), List.of(oneCompleted(end)));
        // 직접 만든 서비스라 트랜잭션 프록시가 없다. 운영처럼 트랜잭션 안에서 저장한다
        memberLocks.prepare(OWNER);
        transactionTemplate.executeWithoutResult(
                status -> writer.write(OWNER, UUID.randomUUID(), data));

        assertThat(queries.weeklyActivities(OWNER, week))
                .singleElement()
                .satisfies(
                        x ->
                                assertThat(x.firstSavedAt())
                                        .isEqualTo(
                                                LocalDateTime.of(
                                                        2025, 3, 19, 10, 30, 0, 123_456_000)));
    }

    // 플랜 S15P31E101-563 T5. 카탈로그에 없는 종목이면 INVALID_INPUT이다.
    // 응답의 종목 이름이 필수 칸이라 이름 없이 돌려줄 수 없다(플랜 6장 기록).
    @Test
    void currentPersonalRecordsOfUnknownExerciseIsRejected() {
        long unknown = Long.MAX_VALUE;

        assertThatThrownBy(() -> queries.currentPersonalRecords(OWNER, unknown))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }

    // 플랜 S15P31E101-563 T5-2. 있는 종목인데 아직 기록이 없으면 빈 목록이다
    @Test
    void currentPersonalRecordsOfExerciseWithoutRecordsIsEmpty() {
        long other =
                catalog.saveAndFlush(
                                new Exercise(
                                        "q101b",
                                        "기록 없는 종목",
                                        "q101b",
                                        BodyPart.CHEST,
                                        Equipment.BARBELL,
                                        true,
                                        new ExerciseRecordingPolicy(
                                                ExerciseRecordType.WEIGHT_REPS,
                                                ExerciseWeightType.EXTERNAL)))
                        .getId();

        ExercisePersonalRecords records = queries.currentPersonalRecords(OWNER, other);

        assertThat(records.exerciseId()).isEqualTo(other);
        assertThat(records.exerciseName()).isEqualTo("기록 없는 종목");
        assertThat(records.records()).isEmpty();
    }

    @Test
    void 완료하지_않은_세트는_볼륨에_넣지_않는다() {
        LocalDateTime at = DAY.atTime(10, 0);
        storeRaw(
                OWNER,
                at,
                List.of(),
                List.of(
                        exerciseData(
                                1,
                                null,
                                true,
                                sets(
                                        at,
                                        WorkoutRecordSetStatus.COMPLETED,
                                        WorkoutRecordSetStatus.SKIPPED))));

        assertThat(queries.totalVolumeKg(OWNER)).isEqualTo(400L);
        assertThat(queries.totalVolumeKg(OWNER + 1)).isZero();
    }

    @Test
    void 무게가_없는_세트는_볼륨에_넣지_않는다() {
        LocalDateTime at = DAY.atTime(10, 0);
        var bodyweight = new WorkoutRecordValues(null, 10, null);
        var timed = new WorkoutRecordValues(null, null, 60);
        var performed =
                List.of(
                        new WorkoutRecordData.ExerciseData(
                                1,
                                null,
                                exerciseId,
                                "맨몸",
                                ExerciseRecordType.REPS,
                                ExerciseWeightType.NONE,
                                90,
                                false,
                                List.of(
                                        new WorkoutRecordData.SetData(
                                                1,
                                                null,
                                                bodyweight,
                                                bodyweight,
                                                WorkoutRecordSetStatus.COMPLETED,
                                                at))),
                        new WorkoutRecordData.ExerciseData(
                                2,
                                null,
                                exerciseId,
                                "시간",
                                ExerciseRecordType.DURATION,
                                ExerciseWeightType.NONE,
                                90,
                                false,
                                List.of(
                                        new WorkoutRecordData.SetData(
                                                1,
                                                null,
                                                timed,
                                                timed,
                                                WorkoutRecordSetStatus.COMPLETED,
                                                at))));
        var data = new WorkoutRecordData(null, null, null, null, at, at, List.of(), performed);
        sessions.store(OWNER, UUID.randomUUID(), data);

        assertThat(queries.totalVolumeKg(OWNER)).isEqualTo(data.totalVolumeKg()).isZero();
    }

    @Test
    void 기록이_없으면_볼륨이_0이다() {
        assertThat(queries.totalVolumeKg(OWNER)).isZero();
    }

    @Test
    void 누적_볼륨은_화면의_기록별_반올림_합계와_같다() {
        LocalDateTime at = DAY.atTime(10, 0);
        var value = new WorkoutRecordValues(new BigDecimal("40.25"), 2, null);
        var performed =
                List.of(
                        exerciseData(
                                1,
                                null,
                                false,
                                List.of(
                                        new WorkoutRecordData.SetData(
                                                1,
                                                null,
                                                value,
                                                value,
                                                WorkoutRecordSetStatus.COMPLETED,
                                                at))));
        var data = new WorkoutRecordData(null, null, null, null, at, at, List.of(), performed);
        storeRaw(OWNER, at, List.of(exerciseData(1, null, false, pending(1))), performed);
        assertThat(queries.totalVolumeKg(OWNER)).isEqualTo(data.totalVolumeKg()).isEqualTo(81L);
        storeRaw(OWNER, at, List.of(), performed);
        long deleted = storeRaw(OWNER, at, List.of(), performed);
        jdbc.update("update workout_session set deleted_at = ? where id = ?", at, deleted);

        assertThat(queries.totalVolumeKg(OWNER)).isEqualTo(2 * data.totalVolumeKg());
    }

    private long storeRaw(
            long member,
            LocalDateTime end,
            List<WorkoutRecordData.ExerciseData> start,
            List<WorkoutRecordData.ExerciseData> performed) {
        var data = new WorkoutRecordData(null, null, null, null, end, end, start, performed);
        var result = sessions.store(member, UUID.randomUUID(), data);
        assertThat(result.status()).isEqualTo(WorkoutSessionStoreResult.Status.CREATED);
        return result.sessionId();
    }

    private WorkoutRecordData.ExerciseData oneCompleted(LocalDateTime at) {
        return exerciseData(1, null, false, sets(at, WorkoutRecordSetStatus.COMPLETED));
    }

    private WorkoutRecordData.ExerciseData exerciseData(
            int order, Integer origin, boolean skipped, List<WorkoutRecordData.SetData> sets) {
        return new WorkoutRecordData.ExerciseData(
                order,
                origin,
                exerciseId,
                "종목" + order,
                ExerciseRecordType.WEIGHT_REPS,
                ExerciseWeightType.EXTERNAL,
                90,
                skipped,
                sets);
    }

    private static List<WorkoutRecordData.SetData> pending(int count) {
        var values = new WorkoutRecordValues(new BigDecimal("40"), 10, null);
        var sets = new ArrayList<WorkoutRecordData.SetData>();
        for (int no = 1; no <= count; no++) {
            sets.add(
                    new WorkoutRecordData.SetData(
                            no, null, values, null, WorkoutRecordSetStatus.PENDING, null));
        }
        return sets;
    }

    private static List<WorkoutRecordData.SetData> sets(
            LocalDateTime completedAt, WorkoutRecordSetStatus... statuses) {
        var values = new WorkoutRecordValues(new BigDecimal("40"), 10, null);
        var sets = new ArrayList<WorkoutRecordData.SetData>();
        for (int i = 0; i < statuses.length; i++) {
            boolean done = statuses[i] == WorkoutRecordSetStatus.COMPLETED;
            sets.add(
                    new WorkoutRecordData.SetData(
                            i + 1,
                            null,
                            values,
                            done ? values : null,
                            statuses[i],
                            done ? completedAt : null));
        }
        return sets;
    }

    /** 종목 셋, 종목마다 완료 세트 둘인 기록을 시작 시각 기준으로 저장한다. */
    private WorkoutRecordData store(LocalDateTime start) {
        LocalDateTime end = start.plusHours(1);
        var performed = new ArrayList<WorkoutRecordData.ExerciseData>();
        for (int order = 1; order <= 3; order++) {
            var sets = new ArrayList<WorkoutRecordData.SetData>();
            for (int no = 1; no <= 2; no++) {
                var values = new WorkoutRecordValues(new BigDecimal("40"), 10, null);
                sets.add(
                        new WorkoutRecordData.SetData(
                                no, null, values, values, WorkoutRecordSetStatus.COMPLETED, end));
            }
            performed.add(
                    new WorkoutRecordData.ExerciseData(
                            order,
                            null,
                            exerciseId,
                            "종목" + order,
                            ExerciseRecordType.WEIGHT_REPS,
                            ExerciseWeightType.EXTERNAL,
                            90,
                            false,
                            sets));
        }
        var data = new WorkoutRecordData(null, null, null, null, start, end, List.of(), performed);
        assertThat(sessions.store(OWNER, UUID.randomUUID(), data).status())
                .isEqualTo(WorkoutSessionStoreResult.Status.CREATED);
        return data;
    }
}
