package com.ssafy.kkugi.domain.workout.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/** 날짜와 수행 기록을 갖지 않는 재사용 구성. 변경은 이 루트를 통해서만 받는다(D01·15). */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Routine {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long memberId;

    @Column(nullable = false, length = 50)
    private String name;

    @Getter(AccessLevel.NONE)
    @OneToMany(mappedBy = "routine", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC")
    private List<RoutineExercise> exercises = new ArrayList<>();

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private LocalDateTime updatedAt;

    public record GoalInput(BigDecimal weightKg, Integer reps, Integer durationSeconds) {}

    public record ExerciseInput(
            Long routineExerciseId, Long exerciseId, Integer restSeconds, List<GoalInput> goals) {}

    private record Prepared(RoutineExercise item, int rest, List<RoutineSetGoal> goals) {}

    public static Routine create(
            Long memberId, String name, List<ExerciseInput> inputs, Map<Long, Exercise> catalog) {
        if (memberId == null || memberId <= 0) {
            throw invalid();
        }
        Routine routine = new Routine();
        routine.memberId = memberId;
        routine.replace(name, inputs, catalog);
        return routine;
    }

    public void replace(String name, List<ExerciseInput> inputs, Map<Long, Exercise> catalog) {
        if (name == null
                || name.isBlank()
                || name.codePointCount(0, name.length()) > 50
                || inputs == null
                || inputs.isEmpty()) {
            throw invalid();
        }
        List<Prepared> prepared = new ArrayList<>();
        Set<Long> retained = new HashSet<>();
        for (ExerciseInput input : inputs) {
            if (input == null
                    || input.exerciseId() == null
                    || input.goals() == null
                    || input.goals().isEmpty()) {
                throw invalid();
            }
            RoutineExercise item;
            if (input.routineExerciseId() != null) {
                if (!retained.add(input.routineExerciseId())) {
                    throw invalid();
                }
                item =
                        exercises.stream()
                                .filter(e -> Objects.equals(e.getId(), input.routineExerciseId()))
                                .findFirst()
                                .orElseThrow(Routine::invalid);
                if (!Objects.equals(item.getExerciseId(), input.exerciseId())) {
                    throw invalid();
                }
            } else {
                Exercise selected = catalog.get(input.exerciseId());
                if (selected == null
                        || !selected.isActive()
                        || selected.getRecordingPolicy() == null
                        || selected.getRecordingPolicy().getRecordType() == null
                        || selected.getRecordingPolicy().getWeightType() == null) {
                    throw new BusinessException(ErrorCode.WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE);
                }
                item = new RoutineExercise(this, input.exerciseId(), selected.getRecordingPolicy());
            }
            int rest = input.restSeconds() == null ? 90 : input.restSeconds();
            if (rest < 0 || rest > 3600) {
                throw invalid();
            }
            List<RoutineSetGoal> goals = new ArrayList<>();
            for (GoalInput goal : input.goals()) {
                if (goal == null) {
                    throw invalid();
                }
                goals.add(
                        RoutineSetGoal.of(
                                item.getRecordingPolicy(),
                                goal.weightKg(),
                                goal.reps(),
                                goal.durationSeconds()));
            }
            prepared.add(new Prepared(item, rest, goals));
        }
        // 모든 입력을 먼저 검증하여 뒤쪽 입력 실패가 기존 구성을 부분 변경하지 않게 한다.
        this.name = name;
        exercises.removeIf(item -> !prepared.stream().anyMatch(change -> change.item() == item));
        for (int i = 0; i < prepared.size(); i++) {
            Prepared change = prepared.get(i);
            change.item().change(i + 1, change.rest(), change.goals());
            if (!exercises.contains(change.item())) {
                exercises.add(change.item());
            }
        }
        exercises.sort(java.util.Comparator.comparingInt(RoutineExercise::getSortOrder));
    }

    /** 종목·세트의 1부터 시작하는 순번으로 목표를 복사한다. */
    public void copyTarget(int exerciseNo, int setNo) {
        if (exerciseNo < 1 || exerciseNo > exercises.size()) {
            throw invalid();
        }
        RoutineExercise item = exercises.get(exerciseNo - 1);
        if (setNo < 1 || setNo > item.getTargets().size()) {
            throw invalid();
        }
        item.appendTarget(item.getTargets().get(setNo - 1).getGoal());
    }

    public List<RoutineExercise> getExercises() {
        return List.copyOf(exercises);
    }

    private static BusinessException invalid() {
        return new BusinessException(ErrorCode.WORKOUT_ROUTINE_INVALID);
    }
}
