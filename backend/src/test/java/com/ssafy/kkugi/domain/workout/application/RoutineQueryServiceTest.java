package com.ssafy.kkugi.domain.workout.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.workout.model.*;
import jakarta.persistence.EntityManagerFactory;
import java.util.List;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 목록 수가 증가해도 쿼리가 늘거나 트랜잭션 밖에서 목표 조회가 실패하지 않아야 한다(T16). */
@SpringBootTest
class RoutineQueryServiceTest {
    private static final long OWNER = 96011L;
    private static final long OTHER = 96012L;
    @Autowired RoutineQueryService queries;
    @Autowired RoutineService service;
    @Autowired ExerciseRepository catalog;
    @Autowired EntityManagerFactory emf;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactions;
    private Statistics statistics;
    private boolean statisticsEnabled;
    private Long exerciseId;

    @BeforeEach
    void setup() {
        statistics = emf.unwrap(SessionFactory.class).getStatistics();
        statisticsEnabled = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        exerciseId =
                catalog.saveAndFlush(
                                new Exercise(
                                        "r96query",
                                        "목록 테스트",
                                        "Query",
                                        BodyPart.CORE,
                                        Equipment.BODYWEIGHT,
                                        true,
                                        new ExerciseRecordingPolicy(
                                                ExerciseRecordType.REPS, ExerciseWeightType.NONE)))
                        .getId();
    }

    @AfterEach
    void cleanup() {
        statistics.setStatisticsEnabled(statisticsEnabled);
        new TransactionTemplate(transactions)
                .executeWithoutResult(
                        status -> {
                            jdbc.update(
                                    "delete from routine_set_target where routine_exercise_id in (select id from routine_exercise where routine_id in (select id from routine where member_id in (?, ?)))",
                                    OWNER,
                                    OTHER);
                            jdbc.update(
                                    "delete from routine_exercise where routine_id in (select id from routine where member_id in (?, ?))",
                                    OWNER,
                                    OTHER);
                            jdbc.update(
                                    "delete from routine where member_id in (?, ?)", OWNER, OTHER);
                            jdbc.update("delete from exercise where source_id = 'r96query'");
                        });
    }

    @Test
    void loadsOwnedListWithBoundedQueries() {
        save(OTHER);
        statistics.clear();
        assertThat(queries.list(OWNER)).isEmpty();
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(1);
        Long first = save(OWNER).getId();
        assertList(1, first);
        for (int i = 1; i < 10; i++) save(OWNER);
        assertList(10, first);
    }

    private void assertList(int size, Long first) {
        statistics.clear();
        List<Routine> routines = queries.list(OWNER);
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(2);
        assertThat(routines)
                .hasSize(size)
                .extracting(Routine::getId)
                .isSorted()
                .doesNotHaveDuplicates();
        assertThat(routines.getFirst().getId()).isEqualTo(first);
        for (Routine routine : routines) {
            assertThat(routine.getMemberId()).isEqualTo(OWNER);
            assertThat(routine.getExercises()).hasSize(2);
            assertThat(routine.getExercises())
                    .extracting(RoutineExercise::getSortOrder)
                    .containsExactly(1, 2);
            for (RoutineExercise item : routine.getExercises()) {
                assertThat(item.getTargets()).hasSize(2);
                assertThat(item.getTargets())
                        .extracting(RoutineSetTarget::getSetNo)
                        .containsExactly(1, 2);
                assertThat(item.getTargets())
                        .extracting(t -> t.getGoal().getTargetReps())
                        .containsExactly(8, 12);
            }
        }
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(2);
    }

    private Routine save(long owner) {
        var item =
                new Routine.ExerciseInput(
                        null,
                        exerciseId,
                        90,
                        List.of(
                                new Routine.GoalInput(null, 8, null),
                                new Routine.GoalInput(null, 12, null)));
        return service.create(owner, new RoutineCommand("목록", List.of(item, item)));
    }
}
