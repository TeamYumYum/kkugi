package com.ssafy.kkugi.domain.workout.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.workout.model.*;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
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

/** 기록·종목·세트 수가 늘어도 조회 쿼리 수가 고정이어야 한다(플랜 T16·T17). */
@SpringBootTest
class WorkoutRecordQueryServiceTest {
    private static final long OWNER = 101011L;
    private static final LocalDate DAY = LocalDate.of(2025, 3, 21);
    @Autowired WorkoutRecordQueryService queries;
    @Autowired WorkoutSessionService sessions;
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
        jdbc.update("delete from workout_record_set");
        jdbc.update("delete from workout_record_exercise");
        jdbc.update("delete from workout_record");
        jdbc.update("delete from workout_session");
        jdbc.update("delete from exercise where source_id = 'q101'");
    }

    @Test
    void listUsesSingleQuery() {
        for (int hour = 6; hour < 9; hour++) store(DAY.atTime(hour, 0));
        statistics.clear();
        List<WorkoutRecordSummary> summaries = queries.list(OWNER, DAY, DAY);
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(1);
        assertThat(summaries).hasSize(3).extracting(WorkoutRecordSummary::endedAt).isSorted();
    }

    @Test
    void detailUsesTwoQueries() {
        WorkoutRecordData data = store(DAY.atTime(6, 0));
        long id = queries.list(OWNER, DAY, DAY).getFirst().sessionId();
        statistics.clear();
        WorkoutSession session = queries.get(OWNER, id);
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(2);
        assertThat(session.content()).isEqualTo(data);
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(2);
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
