package com.ssafy.kkugi.domain.meal.presentation.dto.response;

import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognition;
import com.ssafy.kkugi.domain.meal.model.RecognitionStatus;
import com.ssafy.kkugi.domain.meal.presentation.MealPhotoRecognitionController;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 사진 인식 하나. 사진 식사를 저장할 때 이 ID를 보낸다(S15P31E101-175). */
public record MealPhotoRecognitionResponse(
        @Schema(
                        description = "사진 인식 ID",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "42")
                Long recognitionId,
        @Schema(
                        description = "인식 결과. FAILED면 후보가 없고, 회원은 음식을 검색해 기록하며 사진은 그 식사에 남는다",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                RecognitionStatus status,
        @Schema(
                        description = "인식 후보. RECOGNIZED면 순번 1부터 1~3개, FAILED면 빈 배열",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<RecognitionCandidateResponse> candidates,
        @Schema(
                        description = "사진 주소(서버 기준 경로). 같은 액세스 토큰으로 GET 하면 이미지 바이트가 온다",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "/api/v1/food-recognitions/42/photo")
                String photoUrl) {

    public static MealPhotoRecognitionResponse from(MealPhotoRecognition recognition) {
        return new MealPhotoRecognitionResponse(
                recognition.getId(),
                recognition.getStatus(),
                recognition.getCandidates().stream()
                        .map(RecognitionCandidateResponse::from)
                        .toList(),
                MealPhotoRecognitionController.photoPath(recognition.getId()));
    }
}
