package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.model.BodyPart;
import com.ssafy.kkugi.domain.workout.model.Equipment;
import com.ssafy.kkugi.domain.workout.model.Exercise;
import io.swagger.v3.oas.annotations.media.Schema;

/** 운동 하나. 부위·장비는 코드로 보내고 표시 이름은 폰이 정한다(API 규약 3장). */
public record ExerciseResponse(
        @Schema(
                        description = "운동 ID. 루틴과 운동 기록이 이 값으로 운동을 가리킨다",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                Long id,
        @Schema(
                        description = "한국어 이름. 화면에 보이는 이름",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "바벨 벤치프레스")
                String nameKo,
        @Schema(
                        description = "영어 이름",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "Bench Press: Barbell")
                String nameEn,
        @Schema(description = "부위", nullable = false, requiredMode = Schema.RequiredMode.REQUIRED)
                BodyPart bodyPart,
        @Schema(description = "장비", nullable = false, requiredMode = Schema.RequiredMode.REQUIRED)
                Equipment equipment) {

    public static ExerciseResponse from(Exercise exercise) {
        return new ExerciseResponse(
                exercise.getId(),
                exercise.getNameKo(),
                exercise.getNameEn(),
                exercise.getBodyPart(),
                exercise.getEquipment());
    }
}
