package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.model.ExerciseRecordType;
import com.ssafy.kkugi.domain.workout.model.ExerciseWeightType;
import com.ssafy.kkugi.domain.workout.model.Routine;
import com.ssafy.kkugi.domain.workout.model.RoutineExercise;
import com.ssafy.kkugi.domain.workout.model.RoutineSetTarget;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;

public record RoutineResponse(
        @Schema(description = "루틴 ID", requiredMode = Schema.RequiredMode.REQUIRED) Long id,
        @Schema(description = "루틴 이름", requiredMode = Schema.RequiredMode.REQUIRED) String name,
        @Schema(
                        description = "순서 있는 전체 종목 구성. 텍스트는 exerciseId로 폰 카탈로그와 결합한다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<RoutineExerciseResponse> exercises) {

    public static RoutineResponse from(Routine routine) {
        return new RoutineResponse(
                routine.getId(),
                routine.getName(),
                routine.getExercises().stream().map(RoutineExerciseResponse::from).toList());
    }

    public record RoutineExerciseResponse(
            @Schema(
                            description = "루틴 안의 종목 항목 ID. 유지·수정·재정렬 동안 보존되며 삭제 후 재추가는 새 ID다",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    Long routineExerciseId,
            @Schema(description = "카탈로그 종목 ID", requiredMode = Schema.RequiredMode.REQUIRED)
                    Long exerciseId,
            @Schema(description = "종목 순번. 1부터 연속", requiredMode = Schema.RequiredMode.REQUIRED)
                    int sortOrder,
            @Schema(description = "확정 휴식(초)", requiredMode = Schema.RequiredMode.REQUIRED)
                    int restSeconds,
            @Schema(
                            description = "선택 시 루틴에 보존한 기록 방식. 최신 카탈로그로 덮어쓰지 않는다",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    ExerciseRecordType recordType,
            @Schema(
                            description = "보존된 중량 의미. 일반·추가·보조·없음",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    ExerciseWeightType weightType,
            @Schema(description = "순서 있는 전체 목표", requiredMode = Schema.RequiredMode.REQUIRED)
                    List<RoutineTargetResponse> targets) {

        static RoutineExerciseResponse from(RoutineExercise item) {
            return new RoutineExerciseResponse(
                    item.getId(),
                    item.getExerciseId(),
                    item.getSortOrder(),
                    item.getRestSeconds(),
                    item.getRecordingPolicy().getRecordType(),
                    item.getRecordingPolicy().getWeightType(),
                    item.getTargets().stream().map(RoutineTargetResponse::from).toList());
        }
    }

    public record RoutineTargetResponse(
            @Schema(
                            description = "세트 순번. 1부터 연속. 세트 ID 안정성은 공개하지 않는다",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    int setNo,
            @Schema(
                            description = "목표 kg. WEIGHT_REPS 외에는 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    BigDecimal targetWeightKg,
            @Schema(
                            description = "목표 횟수. DURATION이면 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    Integer targetReps,
            @Schema(
                            description = "목표 초. DURATION 외에는 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    Integer targetDurationSeconds) {

        static RoutineTargetResponse from(RoutineSetTarget target) {
            return new RoutineTargetResponse(
                    target.getSetNo(),
                    target.getGoal().getTargetWeightKg(),
                    target.getGoal().getTargetReps(),
                    target.getGoal().getTargetDurationSeconds());
        }
    }
}
