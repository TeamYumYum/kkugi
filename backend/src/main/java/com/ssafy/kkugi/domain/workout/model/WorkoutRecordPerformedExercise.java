package com.ssafy.kkugi.domain.workout.model;

/** 기록 목록용 집계. 종료 당시 구성(PERFORMED)의 종목 하나와 그 종목의 완료 세트 수다(S15P31E101-643). 여러 기록을 쿼리 한 번으로 읽는다. */
public record WorkoutRecordPerformedExercise(
        Long sessionId,
        Long exerciseId,
        String exerciseName,
        Integer sortOrder,
        Long completedSets) {}
