package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.workout.model.Exercise;
import com.ssafy.kkugi.domain.workout.model.ExerciseRepository;
import com.ssafy.kkugi.domain.workout.model.Routine;
import com.ssafy.kkugi.domain.workout.model.RoutineRepository;
import com.ssafy.kkugi.domain.workout.model.WorkoutScheduleRepository;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 루틴 원본의 온라인 쓰기를 조율한다. 구성의 유효성은 루트와 목표 값 객체가 판단한다. */
@Service
@RequiredArgsConstructor
public class RoutineService {
    private final RoutineRepository repository;
    private final ExerciseRepository catalog;
    private final WorkoutScheduleRepository schedules;

    @Transactional
    public Routine create(Long memberId, RoutineCommand command) {
        checkCommand(command);
        return repository.save(
                Routine.create(
                        memberId, command.name(), command.exercises(), readCatalog(command)));
    }

    @Transactional
    public Routine replace(Long memberId, Long routineId, RoutineCommand command) {
        Routine routine = ownedForUpdate(memberId, routineId);
        checkCommand(command);
        routine.replace(command.name(), command.exercises(), readCatalog(command));
        return routine;
    }

    @Transactional
    public Routine copyTarget(Long memberId, Long routineId, int exerciseNo, int setNo) {
        Routine routine = ownedForUpdate(memberId, routineId);
        routine.copyTarget(exerciseNo, setNo);
        return routine;
    }

    @Transactional
    public void delete(Long memberId, Long routineId) {
        Routine routine = ownedForUpdate(memberId, routineId);
        for (var schedule : schedules.findByRoutineIdForUpdate(routineId)) {
            if (schedule.getCompletedSessionId() == null) {
                schedules.delete(schedule);
            } else {
                schedule.detachRoutine();
            }
        }
        schedules.flush();
        repository.delete(routine);
    }

    private Routine ownedForUpdate(Long memberId, Long routineId) {
        return repository
                .findOwnedForUpdate(routineId, memberId)
                .orElseThrow(() -> new BusinessException(ErrorCode.WORKOUT_ROUTINE_NOT_FOUND));
    }

    private Map<Long, Exercise> readCatalog(RoutineCommand command) {
        List<Long> ids =
                command.exercises().stream()
                        .filter(Objects::nonNull)
                        .filter(input -> input.routineExerciseId() == null)
                        .map(Routine.ExerciseInput::exerciseId)
                        .filter(Objects::nonNull)
                        .distinct()
                        .toList();
        return catalog.findAllById(ids).stream()
                .collect(Collectors.toMap(Exercise::getId, Function.identity()));
    }

    private static void checkCommand(RoutineCommand command) {
        if (command == null || command.exercises() == null) {
            throw new BusinessException(ErrorCode.WORKOUT_ROUTINE_INVALID);
        }
    }
}
