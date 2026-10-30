package com.ssafy.kkugi.domain.workout.model;

import java.time.LocalDateTime;

/** 종목별 최근 수행 기록의 후보 한 줄(S15P31E101-384). 종목 행과 그 세션의 머리 열만 담고 세트는 읽지 않는다. */
public record WorkoutRecentCandidate(
        Long recordExerciseId,
        Long exerciseId,
        Long sessionId,
        String clientUuid,
        LocalDateTime startedAt,
        LocalDateTime endedAt) {}
