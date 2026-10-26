package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.model.ExerciseRecordType;
import com.ssafy.kkugi.domain.workout.model.ExerciseWeightType;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordData;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordSetStatus;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordValues;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** 구조만 검사한다. 범위·조합·시각 순서·완료 세트는 완료 기록 모델이 검증한다. */
public record WorkoutSessionUploadRequest(
        @Schema(
                        description = "기기가 만든 세션 ID. 같은 ID의 재전송은 같은 내용이면 기존 기록을 돌려준다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                @NotNull
                UUID clientUuid,
        @Schema(
                        description = "출처 루틴 ID. 자유 운동이면 생략/null",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                Long routineId,
        @Schema(
                        description =
                                "출처 일정 ID. 본인의 미완료 일정이면 이 기록과 연결한다. routineId·scheduledDate와 함께 보낸다",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                Long scheduleId,
        @Schema(
                        description = "시작 당시 일정의 예정일 사본. scheduleId와 함께 보낸다",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                LocalDate scheduledDate,
        @Schema(
                        description = "시작 당시 루틴 이름 사본(1-100자). routineId와 함께 보낸다",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                String routineName,
        @Schema(description = "운동 시작 시각", requiredMode = Schema.RequiredMode.REQUIRED) @NotNull
                OffsetDateTime startedAt,
        @Schema(
                        description = "운동 종료 시각. 시작 이상, 마지막 완료 세트 이상, 서버 현재 시각 이하",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                @NotNull
                OffsetDateTime endedAt,
        @Schema(
                        description = "시작 당시 구성. 자유 운동이면 빈 배열. 수행 상태 없이 세트는 PENDING이다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                @NotNull
                List<@NotNull @Valid ExerciseRequest> startExercises,
        @Schema(description = "종료 당시 구성", requiredMode = Schema.RequiredMode.REQUIRED) @NotNull
                List<@NotNull @Valid ExerciseRequest> performedExercises) {

    public WorkoutRecordData toData() {
        return new WorkoutRecordData(
                routineId,
                scheduleId,
                scheduledDate,
                routineName,
                WorkoutRecordData.seoul(startedAt),
                WorkoutRecordData.seoul(endedAt),
                startExercises.stream().map(ExerciseRequest::toData).toList(),
                performedExercises.stream().map(ExerciseRequest::toData).toList());
    }

    @Schema(name = "WorkoutSessionExerciseRequest")
    public record ExerciseRequest(
            @Schema(
                            description = "구성 안의 종목 순번(양수, 중복 불가)",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    @NotNull
                    Integer sortOrder,
            @Schema(
                            description = "종료 구성에서 대응하는 시작 종목의 sortOrder. 추가 종목·시작 구성은 생략/null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                    Integer originStartOrder,
            @Schema(description = "카탈로그 종목 ID", requiredMode = Schema.RequiredMode.REQUIRED)
                    @NotNull
                    Long exerciseId,
            @Schema(description = "당시 종목 이름(1-100자)", requiredMode = Schema.RequiredMode.REQUIRED)
                    @NotNull
                    String exerciseName,
            @Schema(description = "당시 기록 방식", requiredMode = Schema.RequiredMode.REQUIRED) @NotNull
                    ExerciseRecordType recordType,
            @Schema(description = "당시 중량 의미", requiredMode = Schema.RequiredMode.REQUIRED) @NotNull
                    ExerciseWeightType weightType,
            @Schema(
                            description = "휴식(초, 0-3600)",
                            minimum = "0",
                            maximum = "3600",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    @NotNull
                    Integer restSeconds,
            @Schema(
                            description = "종목 건너뜀. 생략/null이면 false. 시작 구성에서는 false다",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                    Boolean skipped,
            @Schema(description = "세트 목록", requiredMode = Schema.RequiredMode.REQUIRED) @NotNull
                    List<@NotNull @Valid SetRequest> sets) {

        WorkoutRecordData.ExerciseData toData() {
            return new WorkoutRecordData.ExerciseData(
                    sortOrder,
                    originStartOrder,
                    exerciseId,
                    exerciseName,
                    recordType,
                    weightType,
                    restSeconds,
                    Boolean.TRUE.equals(skipped),
                    sets.stream().map(SetRequest::toData).toList());
        }
    }

    @Schema(name = "WorkoutSessionSetRequest")
    public record SetRequest(
            @Schema(
                            description = "종목 안의 세트 순번(양수, 중복 불가)",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    @NotNull
                    Integer setNo,
            @Schema(
                            description = "종료 구성에서 대응하는 시작 세트의 setNo. 추가 세트·시작 구성은 생략/null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                    Integer originStartSetNo,
            @Schema(description = "세트 목표", requiredMode = Schema.RequiredMode.REQUIRED)
                    @NotNull
                    @Valid
                    ValuesRequest target,
            @Schema(
                            description = "실제 수행값. COMPLETED일 때만 보낸다",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                    @Valid
                    ValuesRequest actual,
            @Schema(
                            description = "세트 상태. 시작 구성은 PENDING",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    @NotNull
                    WorkoutRecordSetStatus status,
            @Schema(
                            description = "세트 완료 시각. COMPLETED일 때만 보내며 시작과 종료 사이다",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                    OffsetDateTime completedAt) {

        WorkoutRecordData.SetData toData() {
            return new WorkoutRecordData.SetData(
                    setNo,
                    originStartSetNo,
                    target.toValues(),
                    actual == null ? null : actual.toValues(),
                    status,
                    completedAt == null ? null : WorkoutRecordData.seoul(completedAt));
        }
    }

    /** 기록 방식에 필요한 값만 보낸다. 무게·횟수는 weightKg·reps, 횟수만은 reps, 시간만은 durationSeconds. */
    @Schema(name = "WorkoutSessionValuesRequest")
    public record ValuesRequest(
            @Schema(
                            description = "중량(kg, 0-1000, 소수 둘째 자리까지)",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                    BigDecimal weightKg,
            @Schema(
                            description = "횟수(1-999)",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                    Integer reps,
            @Schema(
                            description = "수행 시간(초, 1-86400)",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                    Integer durationSeconds) {

        WorkoutRecordValues toValues() {
            return new WorkoutRecordValues(weightKg, reps, durationSeconds);
        }
    }
}
