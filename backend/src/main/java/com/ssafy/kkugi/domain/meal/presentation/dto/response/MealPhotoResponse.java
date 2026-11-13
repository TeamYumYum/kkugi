package com.ssafy.kkugi.domain.meal.presentation.dto.response;

import com.ssafy.kkugi.domain.meal.application.MealPhotoView;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognition;
import com.ssafy.kkugi.domain.meal.model.RecognitionStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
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
                        description =
                                "사진을 읽는 주소(S3 GET presigned URL). 인증 헤더 없이 GET 하며, 유효 시간(10분)이 지나면 응답을 다시 받아 새"
                                        + " 주소를 쓴다. S3로 옮기기 전에 저장된 사진이면 null이다",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example =
                                "https://kkugi-storage.s3.ap-northeast-2.amazonaws.com/meal-photos/2026/10/0b7e3c2a-5f1d-4c8e-9a6b-2d4f8e1c7a90.jpeg?X-Amz-Expires=600&X-Amz-Signature=...")
                String photoUrl,
        @Schema(
                        description =
                                "회원이 인식 결과의 음식을 고쳤는지. 영역의 순위 1과 다른 음식을 골랐거나, 영역을 뺐거나, 후보에 없는 음식을"
                                        + " 더했으면 true다. 양만 바꿨으면 false다. 지금 항목으로 계산한다. 인식에 실패한 사진이면 null",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                Boolean corrected,
        @Schema(
                        description = "모델이 인식한 원본 영역과 후보. 사진 인식 응답과 같은 값이며, 인식에 실패했으면 빈 배열",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                @Size(max = MealPhotoRecognition.MAX_REGIONS)
                List<RecognitionRegionResponse> regions) {

    /** 사진 없는 식사면 null이다. */
    public static MealPhotoResponse from(MealPhotoView photo) {
        if (photo == null) {
            return null;
        }
        return new MealPhotoResponse(
                photo.recognitionId(),
                photo.status(),
                photo.photoUrl(),
                photo.corrected(),
                photo.regions().stream().map(RecognitionRegionResponse::from).toList());
    }
}
