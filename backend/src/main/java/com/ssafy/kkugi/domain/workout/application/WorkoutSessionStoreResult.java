package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.workout.model.WorkoutRecordData;
import java.math.BigDecimal;
import java.util.List;

public record WorkoutSessionStoreResult(
        Status status, Long sessionId, WorkoutRecordData content, List<NewRecord> newRecords) {
    public WorkoutSessionStoreResult {
        newRecords = List.copyOf(newRecords);
    }

    public WorkoutSessionStoreResult(Status status, Long sessionId, WorkoutRecordData content) {
        this(status, sessionId, content, List.of());
    }

    public record NewRecord(long exerciseId, String exerciseName, int reps, BigDecimal weightKg) {}

    public enum Status {
        CREATED,
        REPLAY,
        CONTENT_CONFLICT,
        DELETED,
        OWNER_MISMATCH
    }
}
