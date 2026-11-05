package com.ssafy.kkugi.domain.workout.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.member.application.MemberProfileQueryService;
import com.ssafy.kkugi.domain.member.application.MemberProfileSnapshot;
import com.ssafy.kkugi.domain.workout.application.RoutineRecommendationService.Preview;
import com.ssafy.kkugi.domain.workout.application.RoutineRecommendationService.PreviewExercise;
import com.ssafy.kkugi.domain.workout.application.RoutineRecommendationService.PreviewRoutine;
import com.ssafy.kkugi.domain.workout.application.RoutineRecommendationService.SaveExercise;
import com.ssafy.kkugi.domain.workout.application.RoutineRecommendationService.SaveRoutine;
import com.ssafy.kkugi.domain.workout.model.BodyPart;
import com.ssafy.kkugi.domain.workout.model.Equipment;
import com.ssafy.kkugi.domain.workout.model.Exercise;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordType;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordingPolicy;
import com.ssafy.kkugi.domain.workout.model.ExerciseRepository;
import com.ssafy.kkugi.domain.workout.model.ExerciseWeightType;
import com.ssafy.kkugi.domain.workout.model.RecommendationGoal;
import com.ssafy.kkugi.domain.workout.model.Routine;
import com.ssafy.kkugi.domain.workout.model.RoutineRecommender;
import com.ssafy.kkugi.domain.workout.model.WorkoutStyle;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

/** 플랜 T1-T9. 운동 DB는 추천 묶음의 원본 번호로 만든 가짜 운동이다. ID는 원본 번호의 숫자다. */
class RoutineRecommendationServiceTest {
    private static final long MEMBER = 7L;
    private final MemberProfileQueryService profiles = mock(MemberProfileQueryService.class);
    private final ExerciseRepository catalog = mock(ExerciseRepository.class);
    private final RoutineService routines = mock(RoutineService.class);
    private final RoutineRecommendationService service =
            new RoutineRecommendationService(profiles, catalog, routines);
    private final Map<String, Exercise> db = new HashMap<>();

    @BeforeEach
    void setup() {
        for (int t = 1; t <= 7; t++) {
            for (WorkoutStyle style : WorkoutStyle.values()) {
                RoutineRecommender.recommend(t, style, null)
                        .forEach(
                                r ->
                                        r.exercises()
                                                .forEach(
                                                        e ->
                                                                db.put(
                                                                        e.sourceId(),
                                                                        exercise(
                                                                                e.sourceId(),
                                                                                e.bodyPart(),
                                                                                e.recordType(),
                                                                                true))));
            }
        }
        db.put("0113", exercise("0113", BodyPart.CORE, ExerciseRecordType.DURATION, true));
        db.put("9004", exercise("9004", BodyPart.CARDIO, ExerciseRecordType.DURATION, true));
        db.put("9005", exercise("9005", BodyPart.CARDIO, ExerciseRecordType.DURATION, false));
        given(catalog.findAllBySourceIdIn(any()))
                .willAnswer(
                        call ->
                                ((Collection<String>) call.getArgument(0))
                                        .stream()
                                                .map(db::get)
                                                .filter(java.util.Objects::nonNull)
                                                .toList());
        given(catalog.findAllById(any()))
                .willAnswer(
                        call ->
                                ((Collection<Long>) call.getArgument(0))
                                        .stream()
                                                .map(id -> db.get(String.format("%04d", id)))
                                                .filter(java.util.Objects::nonNull)
                                                .toList());
        goal("MAINTAIN");
    }

    @Test
    void 미리보기는_회원_건강_목표를_쓴다() {
        goal("LOSE");
        Preview preview = service.preview(MEMBER, 3, WorkoutStyle.FULL_BODY);
        assertThat(preview.healthGoal()).isEqualTo(RecommendationGoal.LOSE);
        assertThat(preview.style()).isEqualTo(WorkoutStyle.FULL_BODY);
        assertThat(preview.routines().stream().map(PreviewRoutine::key))
                .containsExactly("FULL_A", "FULL_B", "FULL_C");
        PreviewExercise first = preview.routines().getFirst().exercises().getFirst();
        assertThat(first.slot()).isEqualTo(1);
        assertThat(first.exerciseId()).isEqualTo(122L);
        assertThat(first.nameKo()).isEqualTo("이름0122");
        assertThat(first.recordType()).isEqualTo(ExerciseRecordType.WEIGHT_REPS);
    }

    @Test
    void 프로필이_없거나_모르는_값이면_유지() {
        given(profiles.findProfile(anyLong())).willReturn(Optional.empty());
        assertThat(service.preview(MEMBER, 3, WorkoutStyle.FULL_BODY).healthGoal())
                .isEqualTo(RecommendationGoal.MAINTAIN);
        goal("X");
        assertThat(service.preview(MEMBER, 3, WorkoutStyle.FULL_BODY).healthGoal())
                .isEqualTo(RecommendationGoal.MAINTAIN);
        goal(null);
        assertThat(service.preview(MEMBER, 3, WorkoutStyle.FULL_BODY).healthGoal())
                .isEqualTo(RecommendationGoal.MAINTAIN);
    }

    @Test
    void 꺼진_운동은_미리보기에서_빠진다() {
        db.put("9001", exercise("9001", BodyPart.CARDIO, ExerciseRecordType.DURATION, false));
        db.remove("0291");
        PreviewRoutine fullA =
                service.preview(MEMBER, 3, WorkoutStyle.FULL_BODY).routines().getFirst();
        assertThat(fullA.exercises().stream().map(PreviewExercise::exerciseId))
                .containsExactly(122L, 42L, 25L, 12L, 224L);
        assertThat(fullA.exercises().stream().map(PreviewExercise::slot))
                .containsExactly(1, 2, 3, 4, 5);
        db.remove("0224");
        db.put("0291", exercise("0291", BodyPart.CORE, ExerciseRecordType.REPS, true));
        assertThat(
                        service
                                .preview(MEMBER, 3, WorkoutStyle.FULL_BODY)
                                .routines()
                                .getFirst()
                                .exercises()
                                .stream()
                                .map(PreviewExercise::slot))
                .containsExactly(1, 2, 3, 4, 6);
    }

    @Test
    void 주_1_2회_분할은_전신으로_적용() {
        Preview one = service.preview(MEMBER, 1, WorkoutStyle.SPLIT);
        assertThat(one.style()).isEqualTo(WorkoutStyle.FULL_BODY);
        assertThat(one.routines().stream().map(r -> r.key() + "x" + r.timesPerWeek()))
                .containsExactly("FULL_Ax1");
        Preview two = service.preview(MEMBER, 2, WorkoutStyle.SPLIT);
        assertThat(two.style()).isEqualTo(WorkoutStyle.FULL_BODY);
        assertThat(two.routines().stream().map(r -> r.key() + "x" + r.timesPerWeek()))
                .containsExactly("FULL_Ax1", "FULL_Bx1");
        assertThat(service.preview(MEMBER, 3, WorkoutStyle.SPLIT).style())
                .isEqualTo(WorkoutStyle.SPLIT);
    }

    @Test
    void 저장은_자리의_목표와_휴식을_채운다() {
        goal("LOSE");
        List<Routine.ExerciseInput> inputs =
                saveOne("FULL_A", slots(1, 2, 3, 4, 5, 6, 7), ids(122, 42, 25, 12, 224, 291, 9001));
        assertThat(inputs).hasSize(7);
        assertTargets(inputs.get(0), 122L, 120, 3, new BigDecimal("0"), 10, null);
        assertTargets(inputs.get(4), 224L, 60, 2, new BigDecimal("0"), 12, null);
        assertTargets(inputs.get(5), 291L, 60, 2, null, 12, null);
        assertTargets(inputs.get(6), 9001L, 0, 1, null, null, 1500);
        ArgumentCaptor<RoutineCommand> command = ArgumentCaptor.forClass(RoutineCommand.class);
        verify(routines).create(org.mockito.ArgumentMatchers.eq(MEMBER), command.capture());
        assertThat(command.getValue().name()).isEqualTo("전신 A");
    }

    @Test
    void 같은_종류로_바꾸면_자리_목표를_쓴다() {
        List<Routine.ExerciseInput> inputs = saveOne("FULL_A", slots(1), ids(127));
        assertTargets(inputs.getFirst(), 127L, 120, 3, new BigDecimal("0"), 10, null);
    }

    @Test
    void 다른_종류로_바꾸면_기본_목표() {
        goal("LOSE");
        List<Routine.ExerciseInput> inputs = saveOne("FULL_A", slots(1, 5, 2), ids(113, 113, 9004));
        assertTargets(inputs.get(0), 113L, 120, 3, null, null, 45);
        assertTargets(inputs.get(1), 113L, 60, 2, null, null, 45);
        assertTargets(inputs.get(2), 9004L, 120, 1, null, null, 1500);
        List<Routine.ExerciseInput> fullC = saveOne("FULL_C", slots(6), ids(9004));
        assertTargets(fullC.getFirst(), 9004L, 60, 1, null, null, 1500);
    }

    @Test
    void 유산소_자리는_다른_유산소로_바꿀_수_있다() {
        goal("LOSE");
        assertTargets(
                saveOne("FULL_A", slots(7), ids(9004)).getFirst(), 9004L, 0, 1, null, null, 1500);
        List<Routine.ExerciseInput> cardioCore =
                saveOne("CARDIO_CORE", slots(1, 4, 5), ids(9004, 122, 9004));
        assertTargets(cardioCore.get(0), 9004L, 0, 1, null, null, 1500);
        assertTargets(cardioCore.get(1), 122L, 60, 2, new BigDecimal("0"), 12, null);
        assertTargets(cardioCore.get(2), 9004L, 0, 1, null, null, 600);
    }

    @Test
    void 키와_자리_오류는_거부() {
        List<List<SaveRoutine>> bad =
                List.of(
                        List.of(routine("NOPE", 1, 122)),
                        List.of(routine("FULL_A", 8, 122)),
                        List.of(routine("FULL_A", 0, 122)),
                        List.of(
                                new SaveRoutine(
                                        "FULL_A",
                                        List.of(
                                                new SaveExercise(1, 122L),
                                                new SaveExercise(1, 127L)))),
                        List.of(routine("FULL_A", 1, 122), routine("FULL_A", 2, 42)),
                        List.of(routine("FULL_A", 7, 224)),
                        List.of(routine("CARDIO_CORE", 1, 291)),
                        List.of());
        for (List<SaveRoutine> selection : bad) {
            assertThatThrownBy(() -> service.save(MEMBER, selection))
                    .isInstanceOfSatisfying(
                            BusinessException.class,
                            e ->
                                    assertThat(e.getErrorCode())
                                            .isEqualTo(ErrorCode.WORKOUT_ROUTINE_INVALID));
        }
        verify(routines, never()).create(anyLong(), any());
    }

    @Test
    void 꺼진_운동이_있으면_모두_저장하지_않는다() {
        for (long id : new long[] {9005L, 8888L}) {
            assertThatThrownBy(
                            () ->
                                    service.save(
                                            MEMBER,
                                            List.of(
                                                    routine("FULL_A", 1, 122),
                                                    routine("FULL_B", 1, id))))
                    .isInstanceOfSatisfying(
                            BusinessException.class,
                            e ->
                                    assertThat(e.getErrorCode())
                                            .isEqualTo(
                                                    ErrorCode
                                                            .WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE));
        }
        verify(routines, never()).create(anyLong(), any());
    }

    private List<Routine.ExerciseInput> saveOne(String key, int[] slots, long[] ids) {
        org.mockito.Mockito.clearInvocations(routines);
        service.save(
                MEMBER,
                List.of(
                        new SaveRoutine(
                                key,
                                IntStream.range(0, slots.length)
                                        .mapToObj(i -> new SaveExercise(slots[i], ids[i]))
                                        .toList())));
        ArgumentCaptor<RoutineCommand> command = ArgumentCaptor.forClass(RoutineCommand.class);
        verify(routines, times(1)).create(anyLong(), command.capture());
        return command.getValue().exercises();
    }

    private static void assertTargets(
            Routine.ExerciseInput input,
            long exerciseId,
            int rest,
            int sets,
            BigDecimal weight,
            Integer reps,
            Integer seconds) {
        assertThat(input.exerciseId()).isEqualTo(exerciseId);
        assertThat(input.routineExerciseId()).isNull();
        assertThat(input.restSeconds()).isEqualTo(rest);
        assertThat(input.goals())
                .hasSize(sets)
                .containsOnly(new Routine.GoalInput(weight, reps, seconds));
    }

    private static SaveRoutine routine(String key, int slot, long exerciseId) {
        return new SaveRoutine(key, List.of(new SaveExercise(slot, exerciseId)));
    }

    private static int[] slots(int... values) {
        return values;
    }

    private static long[] ids(long... values) {
        return Arrays.copyOf(values, values.length);
    }

    private void goal(String value) {
        given(profiles.findProfile(anyLong()))
                .willReturn(
                        Optional.of(
                                new MemberProfileSnapshot(null, null, null, null, value, null)));
    }

    private static Exercise exercise(
            String sourceId, BodyPart part, ExerciseRecordType type, boolean active) {
        Exercise exercise =
                new Exercise(
                        sourceId,
                        "이름" + sourceId,
                        "name" + sourceId,
                        part,
                        Equipment.MACHINE,
                        active,
                        new ExerciseRecordingPolicy(
                                type,
                                type == ExerciseRecordType.WEIGHT_REPS
                                        ? ExerciseWeightType.EXTERNAL
                                        : ExerciseWeightType.NONE));
        ReflectionTestUtils.setField(exercise, "id", Long.parseLong(sourceId));
        return exercise;
    }
}
