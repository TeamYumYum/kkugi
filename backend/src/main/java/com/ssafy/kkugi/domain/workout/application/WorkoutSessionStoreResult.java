package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.workout.model.WorkoutRecordData;

public record WorkoutSessionStoreResult(Status status, Long sessionId, WorkoutRecordData content) {
    public enum Status {
        CREATED,
        REPLAY,
        CONTENT_CONFLICT,
        DELETED,
        OWNER_MISMATCH
    }
}
