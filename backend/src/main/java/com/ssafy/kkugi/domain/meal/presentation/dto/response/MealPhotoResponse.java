package com.ssafy.kkugi.domain.meal.presentation.dto.response;

import com.ssafy.kkugi.domain.meal.application.MealPhotoView;
import com.ssafy.kkugi.domain.meal.model.RecognitionStatus;
import com.ssafy.kkugi.domain.meal.presentation.MealPhotoRecognitionController;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 사진 식사의 사진과 모델이 인식한 원본 결과(REQ-MEAL-04·08·12). 원본 결과는 회원이 고쳐도 바뀌지 않는다. */
public record MealPhotoResponse(
        @Schema(
                        description = "사진 인식 ID",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "42")
                long recognitionId,
        @Schema(
                        description = "인식 결과. FAILED면 원본 후보가 없고 수정 여부를 판단하지 않는다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                RecognitionStatus status,
        @Schema(
                        description = "사진 주소(서버 기준 경로). 같은 액세스 토큰으로 GET 하면 이미지 바이트가 온다",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "/api/v1/food-recognitions/42/photo")
                String photoUrl,
        @Schema(
                        description =
                                "회원이 인식 결과의 음식을 고쳤는지. 후보의 음식을 바꿨거나, 고르지 않은 후보가 있거나, 후보에 없는 음식을"
                                        + " 더했으면 true다. 양만 바꿨으면 false다. 지금 항목으로 계산한다. 인식에 실패한 사진이면 null",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                Boolean corrected,
        @Schema(
                        description = "모델이 인식한 원본 후보. 사진 인식 응답과 같은 값이며, 인식에 실패했으면 빈 배열",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<RecognitionCandidateResponse> candidates) {

    /** 사진 없는 식사면 null이다. */
    public static MealPhotoResponse from(MealPhotoView photo) {
        if (photo == null) {
            return null;
        }
        return new MealPhotoResponse(
                photo.recognitionId(),
                photo.status(),
                MealPhotoRecognitionController.photoPath(photo.recognitionId()),
                photo.corrected(),
                photo.candidates().stream().map(RecognitionCandidateResponse::from).toList());
    }
}
