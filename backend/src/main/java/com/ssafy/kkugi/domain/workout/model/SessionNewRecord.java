package com.ssafy.kkugi.domain.workout.model;

import java.math.BigDecimal;

/** 한 세션이 세운 PR 행 하나(S15P31E101-643). 기록 목록이 여러 세션의 PR을 쿼리 한 번으로 읽는다. */
public record SessionNewRecord(
        Long sessionId, Long exerciseId, Integer reps, BigDecimal weightKg) {}
