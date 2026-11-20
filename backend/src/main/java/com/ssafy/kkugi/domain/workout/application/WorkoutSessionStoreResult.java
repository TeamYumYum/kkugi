package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.workout.model.WorkoutRecordData;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 운동 기록 저장의 결과.
 *
 * @param createdAt 세션을 처음 저장한 시각(한국 시간). {@code CREATED}와 {@code REPLAY}에서만 채우고 나머지 상태는 null이다. 업로드
 *     응답이 "이 기록으로 받은 첫 기록 뱃지"를 고르는 기준이다
 */
public record WorkoutSessionStoreResult(
        Status status,
        Long sessionId,
        WorkoutRecordData content,
        List<NewRecord> newRecords,
        LocalDateTime createdAt) {
    public WorkoutSessionStoreResult {
        newRecords = List.copyOf(newRecords);
    }

    public WorkoutSessionStoreResult(Status status, Long sessionId, WorkoutRecordData content) {
        this(status, sessionId, content, List.of(), null);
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
