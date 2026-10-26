package com.ssafy.kkugi.domain.workout.model;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 기록 목록용 읽기 전용 투영. 종목·세트를 읽지 않고 세션과 기록 머리 열만 담는다(S15P31E101-101). */
public record WorkoutRecordSummary(
        Long sessionId,
        String clientUuid,
        Long routineId,
        String routineNameSnapshot,
        LocalDate scheduledDateSnapshot,
        LocalDateTime startedAt,
        LocalDateTime endedAt) {}
