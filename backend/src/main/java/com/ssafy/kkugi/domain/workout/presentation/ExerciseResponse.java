package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.model.BodyPart;
import com.ssafy.kkugi.domain.workout.model.Equipment;
import com.ssafy.kkugi.domain.workout.model.Exercise;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordType;
import com.ssafy.kkugi.domain.workout.model.ExerciseWeightType;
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
                Equipment equipment,
        @Schema(
                        description = "종목의 고정 기록 방식: 무게·횟수, 횟수만, 시간만",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                ExerciseRecordType recordType,
        @Schema(
                        description = "중량 의미: 일반, 맨몸 추가(체중 미합산), 보조(양수), 중량 없음",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                ExerciseWeightType weightType,
        @Schema(
                        description = "시작 자세 그림의 공개 URL. 인증 없이 받는다. 그림이 없으면 null",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = IMAGE_BASE_URL + "0042-relaxation.png")
                String startImageUrl,
        @Schema(
                        description = "끝 자세 그림의 공개 URL. 인증 없이 받는다. 그림이 없으면 null",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = IMAGE_BASE_URL + "0042-tension.png")
                String endImageUrl) {

    /**
     * 운동 그림을 두는 S3 공개 경로(S15P31E101-280). 버킷 정책이 이 경로만 공개 읽기로 연다. 비밀값이 아니고 환경마다 같으므로 설정으로 빼지 않는다.
     */
    static final String IMAGE_BASE_URL =
            "https://kkugi-storage.s3.ap-northeast-2.amazonaws.com/exercise-images/";

    public static ExerciseResponse from(Exercise exercise) {
        return new ExerciseResponse(
                exercise.getId(),
                exercise.getNameKo(),
                exercise.getNameEn(),
                exercise.getBodyPart(),
                exercise.getEquipment(),
                exercise.getRecordingPolicy().getRecordType(),
                exercise.getRecordingPolicy().getWeightType(),
                imageUrl(exercise.getStartImage()),
                imageUrl(exercise.getEndImage()));
    }

    private static String imageUrl(String fileName) {
        return fileName == null ? null : IMAGE_BASE_URL + fileName;
    }
}
