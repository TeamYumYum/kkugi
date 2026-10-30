package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.workout.model.WorkoutRecordData;
import java.time.LocalDateTime;

/** 한 종목의 가장 최근 수행 기록(D30, S15P31E101-384). 고른 세션의 머리 열과 그 세션 종료 구성의 종목 하나다. */
public record WorkoutRecentExercise(
        Long sessionId,
        String clientUuid,
        LocalDateTime startedAt,
        LocalDateTime endedAt,
        WorkoutRecordData.ExerciseData exercise) {}
