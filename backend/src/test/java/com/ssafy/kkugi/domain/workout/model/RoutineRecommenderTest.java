package com.ssafy.kkugi.domain.workout.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.domain.workout.model.RoutineRecommender.RecommendedExercise;
import com.ssafy.kkugi.domain.workout.model.RoutineRecommender.RecommendedRoutine;
import com.ssafy.kkugi.domain.workout.model.RoutineRecommender.RecommendedSet;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 추천 묶음과 건강 목표 규칙(REQ-WORKOUT-32, D52, D53, S15P31E101-488). */
class RoutineRecommenderTest {
    private static final RecommendationGoal[] GOALS = {
        RecommendationGoal.LOSE, RecommendationGoal.MAINTAIN, RecommendationGoal.GAIN, null
    };

    @Test
    void 모든_조합의_주당_횟수_합이_입력과_같다() {
        for (int times = 1; times <= 7; times++) {
            for (WorkoutStyle style : WorkoutStyle.values()) {
                for (RecommendationGoal goal : GOALS) {
                    List<RecommendedRoutine> routines =
                            RoutineRecommender.recommend(times, style, goal);
                    String label = times + " " + style + " " + goal;
                    assertThat(routines).as(label).isNotEmpty();
                    assertThat(routines.stream().map(RecommendedRoutine::name))
                            .as(label)
                            .doesNotHaveDuplicates();
                    assertThat(routines.stream().mapToInt(RecommendedRoutine::timesPerWeek).sum())
                            .as(label)
                            .isEqualTo(times);
                    routines.forEach(r -> assertThat(r.exercises()).as(label).isNotEmpty());
                }
            }
        }
    }

    @Test
    void 주_1회_분할은_전신을_준다() {
        assertThat(names(RoutineRecommender.recommend(1, WorkoutStyle.SPLIT, null)))
                .containsExactly("전신 A x1");
    }

    @Test
    void 분할_2_3회는_전신을_섞는다() {
        assertThat(names(RoutineRecommender.recommend(2, WorkoutStyle.SPLIT, null)))
                .containsExactly("전신 A x1", "전신 B x1");
        assertThat(names(RoutineRecommender.recommend(3, WorkoutStyle.SPLIT, null)))
                .containsExactly("상체 A x1", "하체 A x1", "전신 A x1");
    }

    @Test
    void 건강_목표마다_세트와_유산소가_다르고_횟수는_기본_보조로_정한다() {
        assertGoal(RecommendationGoal.LOSE, 3, 2, 25);
        assertGoal(RecommendationGoal.MAINTAIN, 3, 2, 15);
        assertGoal(RecommendationGoal.GAIN, 4, 3, 10);
        assertThat(RoutineRecommender.recommend(3, WorkoutStyle.FULL_BODY, null))
                .isEqualTo(
                        RoutineRecommender.recommend(
                                3, WorkoutStyle.FULL_BODY, RecommendationGoal.MAINTAIN));
    }

    @Test
    void 휴식은_기본_보조_유산소로_정한다() {
        List<RecommendedExercise> fullA =
                RoutineRecommender.recommend(3, WorkoutStyle.FULL_BODY, null)
                        .getFirst()
                        .exercises();
        assertThat(fullA.stream().map(e -> e.sourceId() + ":" + e.restSeconds()))
                .containsExactly(
                        "0122:120",
                        "0042:120",
                        "0025:120",
                        "0012:120",
                        "0224:60",
                        "0291:60",
                        "9001:0");
    }

    @Test
    void 근력_루틴은_러닝머신으로_끝난다() {
        allRoutines()
                .filter(r -> !r.name().equals("유산소·코어"))
                .forEach(
                        r -> {
                            RecommendedExercise last = r.exercises().getLast();
                            assertThat(last.sourceId()).as(r.name()).isEqualTo("9001");
                            assertThat(last.sets()).as(r.name()).hasSize(1);
                        });
    }

    @Test
    void 부위마다_주_2회_이상() {
        for (WorkoutStyle style : WorkoutStyle.values()) {
            for (int times = 2; times <= 7; times++) {
                List<RecommendedRoutine> routines =
                        RoutineRecommender.recommend(times, style, null);
                for (BodyPart part :
                        List.of(
                                BodyPart.LOWER_BODY,
                                BodyPart.CHEST,
                                BodyPart.BACK,
                                BodyPart.SHOULDER,
                                BodyPart.ARM,
                                BodyPart.CORE)) {
                    int weekly =
                            routines.stream()
                                    .filter(
                                            r ->
                                                    r.exercises().stream()
                                                            .anyMatch(e -> e.bodyPart() == part))
                                    .mapToInt(RecommendedRoutine::timesPerWeek)
                                    .sum();
                    assertThat(weekly)
                            .as(times + " " + style + " " + part)
                            .isGreaterThanOrEqualTo(2);
                }
            }
        }
    }

    @Test
    void 주_7회는_유산소_코어_하루를_더한다() {
        assertThat(names(RoutineRecommender.recommend(7, WorkoutStyle.FULL_BODY, null)))
                .containsExactly("전신 A x2", "전신 B x2", "전신 C x2", "유산소·코어 x1");
        assertThat(names(RoutineRecommender.recommend(7, WorkoutStyle.SPLIT, null)))
                .containsExactly("밀기 x2", "당기기 x2", "하체 A x2", "유산소·코어 x1");

        List<RecommendedExercise> cardioCore =
                RoutineRecommender.recommend(7, WorkoutStyle.SPLIT, RecommendationGoal.GAIN)
                        .getLast()
                        .exercises();
        assertThat(cardioCore.stream().map(RecommendedExercise::sourceId))
                .containsExactly("9002", "0291", "0021", "0113", "9003");
        assertThat(cardioCore.getFirst().sets()).containsExactly(new RecommendedSet(null, 600));
        assertThat(cardioCore.getLast().sets()).containsExactly(new RecommendedSet(null, 600));
        assertThat(cardioCore.get(1).sets()).hasSize(3).containsOnly(new RecommendedSet(12, null));
        assertThat(cardioCore.stream().map(RecommendedExercise::restSeconds))
                .containsExactly(0, 60, 60, 60, 0);
    }

    @Test
    void 시간_종목과_횟수_종목의_목표() {
        RecommendedRoutine fullC =
                RoutineRecommender.recommend(3, WorkoutStyle.FULL_BODY, RecommendationGoal.LOSE)
                        .get(2);
        assertThat(exercise(fullC, "0113").sets())
                .hasSize(2)
                .containsOnly(new RecommendedSet(null, 45));
        RecommendedRoutine fullA =
                RoutineRecommender.recommend(3, WorkoutStyle.FULL_BODY, RecommendationGoal.LOSE)
                        .getFirst();
        assertThat(exercise(fullA, "0291").sets())
                .hasSize(2)
                .containsOnly(new RecommendedSet(12, null));
    }

    @Test
    void 묶음_종목이_시드에_있고_부위와_기록_방식이_맞다() throws IOException {
        Map<String, List<String>> seed = ExerciseCatalogSeedTest.seedRows();
        assertThat(allRoutines().map(RecommendedRoutine::name).distinct()).hasSize(10);
        List<RecommendedExercise> exercises =
                allRoutines().flatMap(r -> r.exercises().stream()).toList();
        assertThat(exercises).isNotEmpty();
        exercises.forEach(
                e -> {
                    assertThat(seed).as(e.sourceId()).containsKey(e.sourceId());
                    List<String> row = seed.get(e.sourceId());
                    assertThat(row.get(3)).as(e.sourceId()).isEqualTo(e.bodyPart().name());
                    assertThat(row.get(6)).as(e.sourceId()).isEqualTo(e.recordType().name());
                });
    }

    @Test
    void 종류별_기본_목표() {
        RecommendationGoal lose = RecommendationGoal.LOSE;
        assertThat(RoutineRecommender.defaultSets(true, false, ExerciseRecordType.DURATION, lose))
                .hasSize(3)
                .containsOnly(new RecommendedSet(null, 45));
        assertThat(RoutineRecommender.defaultSets(true, false, ExerciseRecordType.REPS, lose))
                .hasSize(3)
                .containsOnly(new RecommendedSet(10, null));
        assertThat(
                        RoutineRecommender.defaultSets(
                                true, false, ExerciseRecordType.WEIGHT_REPS, lose))
                .hasSize(3)
                .containsOnly(new RecommendedSet(10, null));
        assertThat(RoutineRecommender.defaultSets(true, true, ExerciseRecordType.DURATION, lose))
                .containsExactly(new RecommendedSet(null, 1500));
        assertThat(RoutineRecommender.defaultSets(false, false, ExerciseRecordType.DURATION, lose))
                .hasSize(2)
                .containsOnly(new RecommendedSet(null, 45));
        assertThat(RoutineRecommender.defaultSets(false, false, ExerciseRecordType.REPS, lose))
                .hasSize(2)
                .containsOnly(new RecommendedSet(12, null));
        assertThat(
                        RoutineRecommender.defaultSets(
                                false, false, ExerciseRecordType.WEIGHT_REPS, lose))
                .hasSize(2)
                .containsOnly(new RecommendedSet(12, null));
        assertThat(RoutineRecommender.defaultSets(false, true, ExerciseRecordType.DURATION, lose))
                .containsExactly(new RecommendedSet(null, 1500));
    }

    @Test
    void 키로_루틴을_찾는다() {
        assertThat(RoutineRecommender.routine("FULL_A", null).orElseThrow().name())
                .isEqualTo("전신 A");
        assertThat(RoutineRecommender.routine("NOPE", null)).isEmpty();
        assertThat(RoutineRecommender.routine(null, null)).isEmpty();
        assertThat(allRoutines().map(RecommendedRoutine::key).distinct()).hasSize(10);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 8})
    void 범위_밖_횟수는_거부한다(int times) {
        assertThatThrownBy(() -> RoutineRecommender.recommend(times, WorkoutStyle.FULL_BODY, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static void assertGoal(
            RecommendationGoal goal, int baseSets, int accessorySets, int minutes) {
        List<RecommendedExercise> fullA =
                RoutineRecommender.recommend(3, WorkoutStyle.FULL_BODY, goal)
                        .getFirst()
                        .exercises();
        assertThat(exercise(fullA, "0122").sets())
                .as(goal.name())
                .hasSize(baseSets)
                .containsOnly(new RecommendedSet(10, null));
        assertThat(exercise(fullA, "0224").sets())
                .as(goal.name())
                .hasSize(accessorySets)
                .containsOnly(new RecommendedSet(12, null));
        assertThat(exercise(fullA, "9001").sets())
                .as(goal.name())
                .containsExactly(new RecommendedSet(null, minutes * 60));
    }

    private static RecommendedExercise exercise(RecommendedRoutine routine, String sourceId) {
        return exercise(routine.exercises(), sourceId);
    }

    private static RecommendedExercise exercise(List<RecommendedExercise> list, String sourceId) {
        return list.stream().filter(e -> e.sourceId().equals(sourceId)).findFirst().orElseThrow();
    }

    private static List<String> names(List<RecommendedRoutine> routines) {
        return routines.stream().map(r -> r.name() + " x" + r.timesPerWeek()).toList();
    }

    private static Stream<RecommendedRoutine> allRoutines() {
        return Stream.iterate(1, i -> i + 1)
                .limit(7)
                .flatMap(
                        times ->
                                Arrays.stream(WorkoutStyle.values())
                                        .flatMap(
                                                style ->
                                                        RoutineRecommender.recommend(
                                                                times, style, null)
                                                                .stream()));
    }
}
