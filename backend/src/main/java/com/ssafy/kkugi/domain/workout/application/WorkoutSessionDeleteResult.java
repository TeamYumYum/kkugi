package com.ssafy.kkugi.domain.workout.application;

public record WorkoutSessionDeleteResult(Status status) {
    public enum Status {
        DELETED,
        ALREADY_DELETED,
        NOT_FOUND,
        OWNER_MISMATCH
    }
}
