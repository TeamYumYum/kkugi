package com.ssafy.kkugi.domain.workout.model;

import java.time.LocalDateTime;

/** 기록 종목 하나의 세트 수 집계. 주간 판정용 조회가 세션 시각과 함께 한 번의 쿼리로 읽는다. */
public record WorkoutExerciseSetTally(
        Long sessionId,
        LocalDateTime endedAt,
        LocalDateTime firstSavedAt,
        WorkoutRecordComposition composition,
        Integer sortOrder,
        Integer originStartOrder,
        Boolean skipped,
        Long totalSets,
        Long completedSets) {}
