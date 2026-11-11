package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.member.application.MemberProfileQueryService;
import com.ssafy.kkugi.domain.member.application.MemberProfileSnapshot;
import com.ssafy.kkugi.domain.workout.model.BodyPart;
import com.ssafy.kkugi.domain.workout.model.Exercise;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordType;
import com.ssafy.kkugi.domain.workout.model.ExerciseRepository;
import com.ssafy.kkugi.domain.workout.model.RecommendationGoal;
import com.ssafy.kkugi.domain.workout.model.Routine;
import com.ssafy.kkugi.domain.workout.model.RoutineRecommender;
import com.ssafy.kkugi.domain.workout.model.RoutineRecommender.RecommendedExercise;
import com.ssafy.kkugi.domain.workout.model.RoutineRecommender.RecommendedRoutine;
import com.ssafy.kkugi.domain.workout.model.RoutineRecommender.RecommendedSet;
import com.ssafy.kkugi.domain.workout.model.WorkoutStyle;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 주간 목표 루틴 추천의 미리보기와 저장(REQ-WORKOUT-32, S15P31E101-489). 건강 목표는 Member 공개 조회로 읽는다. 세트·횟수·휴식은 저장할 때
 * 원래 자리와 실제 운동으로 정한다(D52, D53).
 */
@Service
@RequiredArgsConstructor
public class RoutineRecommendationService {
    private final MemberProfileQueryService profiles;
    private final ExerciseRepository catalog;
    private final RoutineService routines;

    /** 미리보기. 없거나 꺼진 운동의 자리는 빼고, 남은 자리는 원래 번호를 둔다. */
    @Transactional(readOnly = true)
    public Preview preview(Long memberId, int timesPerWeek, WorkoutStyle style) {
        RecommendationGoal goal = goalOf(memberId);
        List<RecommendedRoutine> recommended =
                RoutineRecommender.recommend(timesPerWeek, style, goal);
        Set<String> sourceIds =
                recommended.stream()
                        .flatMap(r -> r.exercises().stream())
                        .map(RecommendedExercise::sourceId)
                        .collect(Collectors.toSet());
        Map<String, Exercise> active =
                catalog.findAllBySourceIdIn(sourceIds).stream()
                        .filter(Exercise::isActive)
                        .collect(Collectors.toMap(Exercise::getSourceId, Function.identity()));
        List<PreviewRoutine> result = new ArrayList<>();
        for (RecommendedRoutine routine : recommended) {
            List<PreviewExercise> exercises = new ArrayList<>();
            for (int i = 0; i < routine.exercises().size(); i++) {
                Exercise exercise = active.get(routine.exercises().get(i).sourceId());
                if (exercise != null) {
                    exercises.add(
                            new PreviewExercise(
                                    i + 1,
                                    exercise.getId(),
                                    exercise.getNameKo(),
                                    exercise.getBodyPart(),
                                    exercise.getRecordingPolicy().getRecordType()));
                }
            }
            if (!exercises.isEmpty()) {
                result.add(
                        new PreviewRoutine(
                                routine.key(), routine.name(), routine.timesPerWeek(), exercises));
            }
        }
        return new Preview(RoutineRecommender.appliedStyle(timesPerWeek, style), goal, result);
    }

    /**
     * 고른 추천 루틴을 한 트랜잭션에 모두 저장한다. 하나라도 실패하면 아무것도 저장하지 않는다. 순서: 키·자리 검사 → 운동 한 번에 읽기(없거나 꺼진 운동) → 유산소
     * 자리 검사 → 명령 만들기 → 저장. 앞 단계의 오류가 먼저 나온다.
     */
    @Transactional
    public List<Routine> save(Long memberId, List<SaveRoutine> selected) {
        return save(memberId, selected, RoutineRecommender::routine);
    }

    /**
     * 위와 같은 규칙으로 저장하되 키에 맞는 추천 루틴을 {@code templateOf}에서 찾는다. AI 추천 저장이 같은 규칙을 쓰려고
     * 연다(REQ-WORKOUT-01, S15P31E101-573).
     */
    @Transactional
    public List<Routine> save(
            Long memberId,
            List<SaveRoutine> selected,
            BiFunction<String, RecommendationGoal, Optional<RecommendedRoutine>> templateOf) {
        if (selected == null || selected.isEmpty()) {
            throw invalid();
        }
        RecommendationGoal goal = goalOf(memberId);
        Set<String> keys = new HashSet<>();
        List<RecommendedRoutine> templates = new ArrayList<>();
        for (SaveRoutine routine : selected) {
            if (routine == null
                    || !keys.add(routine.key())
                    || routine.exercises() == null
                    || routine.exercises().isEmpty()) {
                throw invalid();
            }
            RecommendedRoutine template =
                    templateOf.apply(routine.key(), goal).orElseThrow(this::invalid);
            Set<Integer> slots = new HashSet<>();
            for (SaveExercise exercise : routine.exercises()) {
                if (exercise == null
                        || exercise.slot() == null
                        || exercise.slot() < 1
                        || exercise.slot() > template.exercises().size()
                        || !slots.add(exercise.slot())
                        || exercise.exerciseId() == null) {
                    throw invalid();
                }
            }
            templates.add(template);
        }

        Set<Long> ids =
                selected.stream()
                        .flatMap(r -> r.exercises().stream())
                        .map(SaveExercise::exerciseId)
                        .collect(Collectors.toSet());
        Map<Long, Exercise> exercises =
                catalog.findAllById(ids).stream()
                        .collect(Collectors.toMap(Exercise::getId, Function.identity()));
        if (exercises.size() != ids.size()
                || exercises.values().stream().anyMatch(e -> !e.isActive())) {
            throw new BusinessException(ErrorCode.WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE);
        }
        // 유산소 자리에는 유산소만 넣는다. 근력 운동은 근력 자리에서 바꾸거나 세부 설정에서 더한다
        for (int i = 0; i < selected.size(); i++) {
            RecommendedRoutine template = templates.get(i);
            for (SaveExercise e : selected.get(i).exercises()) {
                if (template.exercises().get(e.slot() - 1).bodyPart() == BodyPart.CARDIO
                        && exercises.get(e.exerciseId()).getBodyPart() != BodyPart.CARDIO) {
                    throw invalid();
                }
            }
        }

        List<RoutineCommand> commands = new ArrayList<>();
        for (int i = 0; i < selected.size(); i++) {
            RecommendedRoutine template = templates.get(i);
            List<Routine.ExerciseInput> inputs =
                    selected.get(i).exercises().stream()
                            .map(
                                    e ->
                                            input(
                                                    template.exercises().get(e.slot() - 1),
                                                    exercises.get(e.exerciseId()),
                                                    goal))
                            .toList();
            commands.add(new RoutineCommand(template.name(), inputs));
        }
        return commands.stream().map(command -> routines.create(memberId, command)).toList();
    }

    /** 자리와 종류(유산소 부위 여부 + 기록 방식)가 같으면 자리의 목표를, 다르면 그 종류의 기본 목표를 쓴다. 휴식은 늘 자리의 휴식이다. */
    private static Routine.ExerciseInput input(
            RecommendedExercise slot, Exercise exercise, RecommendationGoal goal) {
        ExerciseRecordType type = exercise.getRecordingPolicy().getRecordType();
        boolean cardio = exercise.getBodyPart() == BodyPart.CARDIO;
        List<RecommendedSet> sets =
                cardio == (slot.bodyPart() == BodyPart.CARDIO) && type == slot.recordType()
                        ? slot.sets()
                        : RoutineRecommender.defaultSets(slot.base(), cardio, type, goal);
        BigDecimal weight = type == ExerciseRecordType.WEIGHT_REPS ? BigDecimal.ZERO : null;
        return new Routine.ExerciseInput(
                null,
                exercise.getId(),
                slot.restSeconds(),
                sets.stream()
                        .map(s -> new Routine.GoalInput(weight, s.reps(), s.durationSeconds()))
                        .toList());
    }

    /** 프로필이 없거나 값이 없거나 모르는 값이면 유지 규칙이다(D52). */
    private RecommendationGoal goalOf(Long memberId) {
        String value =
                profiles.findProfile(memberId).map(MemberProfileSnapshot::healthGoal).orElse(null);
        if (value == null) {
            return RecommendationGoal.MAINTAIN;
        }
        try {
            return RecommendationGoal.valueOf(value);
        } catch (IllegalArgumentException e) {
            return RecommendationGoal.MAINTAIN;
        }
    }

    private BusinessException invalid() {
        return new BusinessException(ErrorCode.WORKOUT_ROUTINE_INVALID);
    }

    public record Preview(
            WorkoutStyle style, RecommendationGoal healthGoal, List<PreviewRoutine> routines) {}

    public record PreviewRoutine(
            String key, String name, int timesPerWeek, List<PreviewExercise> exercises) {}

    public record PreviewExercise(
            int slot,
            Long exerciseId,
            String nameKo,
            BodyPart bodyPart,
            ExerciseRecordType recordType) {}

    public record SaveRoutine(String key, List<SaveExercise> exercises) {}

    public record SaveExercise(Integer slot, Long exerciseId) {}
}
