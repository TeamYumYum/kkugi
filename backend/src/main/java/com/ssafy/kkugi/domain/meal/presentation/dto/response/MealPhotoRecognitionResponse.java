package com.ssafy.kkugi.domain.meal.presentation.dto.response;

import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognition;
import com.ssafy.kkugi.domain.meal.model.RecognitionStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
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
                        description =
                                "인식 영역. RECOGNIZED면 영역 번호 1부터 1~6개이고 영역마다 후보가 1~3개다. 탐지한 영역은 모두 상자가 있고,"
                                        + " 사진 전체 영역 하나면 상자가 없다. 2026-11-13 이전 결과는 영역이 여럿이어도 상자가 없다. FAILED면 빈 배열",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                @Size(max = MealPhotoRecognition.MAX_REGIONS)
                List<RecognitionRegionResponse> regions,
        @Schema(
                        description =
                                "사진을 읽는 주소(S3 GET presigned URL). 인증 헤더 없이 GET 하며, 유효 시간(10분)이 지나면 응답을 다시 받아 새"
                                        + " 주소를 쓴다. S3로 옮기기 전에 저장된 사진이면 null이다",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example =
                                "https://kkugi-storage.s3.ap-northeast-2.amazonaws.com/meal-photos/2026/10/0b7e3c2a-5f1d-4c8e-9a6b-2d4f8e1c7a90.jpeg?X-Amz-Expires=600&X-Amz-Signature=...")
                String photoUrl) {

    /**
     * @param photoUrl 사진을 읽는 주소({@code MealPhotoUrls}). 회원 소유를 확인한 사진 인식에서만 만든다
     */
    public static MealPhotoRecognitionResponse from(
            MealPhotoRecognition recognition, String photoUrl) {
        return new MealPhotoRecognitionResponse(
                recognition.getId(),
                recognition.getStatus(),
                recognition.getRegions().stream().map(RecognitionRegionResponse::from).toList(),
                photoUrl);
    }
}
