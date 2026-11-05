package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.application.RoutineRecommendationService.Preview;
import com.ssafy.kkugi.domain.workout.application.RoutineRecommendationService.PreviewExercise;
import com.ssafy.kkugi.domain.workout.application.RoutineRecommendationService.PreviewRoutine;
import com.ssafy.kkugi.domain.workout.model.BodyPart;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordType;
import com.ssafy.kkugi.domain.workout.model.RecommendationGoal;
import com.ssafy.kkugi.domain.workout.model.WorkoutStyle;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record RoutineRecommendationResponse(
        @Schema(
                        description = "적용한 운동 방식. 분할 1·2회는 묶음이 전신과 같아 FULL_BODY다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                WorkoutStyle style,
        @Schema(
                        description = "적용한 건강 목표. 회원 프로필에 없거나 모르는 값이면 MAINTAIN",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                RecommendationGoal healthGoal,
        @Schema(description = "추천 루틴. 한 주에 나눠 한다", requiredMode = Schema.RequiredMode.REQUIRED)
                List<RecommendedRoutineResponse> routines) {

    public static RoutineRecommendationResponse from(Preview preview) {
        return new RoutineRecommendationResponse(
                preview.style(),
                preview.healthGoal(),
                preview.routines().stream().map(RecommendedRoutineResponse::from).toList());
    }

    public record RecommendedRoutineResponse(
            @Schema(
                            description = "추천 루틴 키. 저장 요청에 그대로 보낸다. 값이 늘 수 있으니 열거형으로 다루지 않는다",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "FULL_A")
                    String key,
            @Schema(description = "루틴 이름", requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(description = "주당 권장 횟수", requiredMode = Schema.RequiredMode.REQUIRED)
                    int timesPerWeek,
            @Schema(
                            description = "종목. 세트·횟수·휴식은 주지 않는다. 꺼진 운동의 자리는 빠진다",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    List<RecommendedExerciseResponse> exercises) {

        static RecommendedRoutineResponse from(PreviewRoutine routine) {
            return new RecommendedRoutineResponse(
                    routine.key(),
                    routine.name(),
                    routine.timesPerWeek(),
                    routine.exercises().stream().map(RecommendedExerciseResponse::from).toList());
        }
    }

    public record RecommendedExerciseResponse(
            @Schema(
                            description = "루틴 안의 자리 번호. 1부터. 빠진 자리가 있으면 연속하지 않는다",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    int slot,
            @Schema(description = "카탈로그 종목 ID", requiredMode = Schema.RequiredMode.REQUIRED)
                    Long exerciseId,
            @Schema(description = "한국어 이름", requiredMode = Schema.RequiredMode.REQUIRED)
                    String nameKo,
            @Schema(
                            description = "부위. CARDIO 자리는 유산소 운동으로만 바꿀 수 있다",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    BodyPart bodyPart,
            @Schema(description = "기록 방식", requiredMode = Schema.RequiredMode.REQUIRED)
                    ExerciseRecordType recordType) {

        static RecommendedExerciseResponse from(PreviewExercise exercise) {
            return new RecommendedExerciseResponse(
                    exercise.slot(),
                    exercise.exerciseId(),
                    exercise.nameKo(),
                    exercise.bodyPart(),
                    exercise.recordType());
        }
    }
}
