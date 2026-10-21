package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.workout.model.Routine;
import com.ssafy.kkugi.domain.workout.model.RoutineExercise;
import com.ssafy.kkugi.domain.workout.model.RoutineRepository;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RoutineQueryService {
    private final RoutineRepository repository;

    /** 두 컬렉션을 동시에 fetch join하지 않고 읽기 트랜잭션 안에서 전체 구성을 읽는다. */
    public Routine get(Long memberId, Long routineId) {
        Routine routine =
                repository
                        .findByIdAndMemberId(routineId, memberId)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.WORKOUT_ROUTINE_NOT_FOUND));
        for (RoutineExercise item : routine.getExercises()) {
            item.getTargets();
        }
        return routine;
    }
}
