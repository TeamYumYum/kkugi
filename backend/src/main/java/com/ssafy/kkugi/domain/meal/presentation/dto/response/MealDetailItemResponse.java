package com.ssafy.kkugi.domain.meal.presentation.dto.response;

import com.ssafy.kkugi.domain.meal.model.MealItem;
import io.swagger.v3.oas.annotations.media.Schema;

/** 음식 항목 하나. 음식 목록에 없는 음식은 음식 ID가 없고 양과 영양이 0이다. */
public record MealDetailItemResponse(
        @Schema(
                        description = "음식 목록의 음식 ID. 목록에 없는 음식이면 null",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "7")
                Long foodId,
        @Schema(description = "음식 이름", requiredMode = Schema.RequiredMode.REQUIRED, example = "쌀밥")
                String foodName,
        @Schema(
                        description = "양(그램). 목록에 없는 음식은 0",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "210")
                int grams,
        @Schema(
                        description = "음식 목록에 있는 음식인지. false면 화면에 영양 정보 없음을 표시한다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                boolean listed,
        @Schema(description = "이 항목의 영양", requiredMode = Schema.RequiredMode.REQUIRED)
                MealNutritionValueResponse nutrition,
        @Schema(
                        description = "이 항목이 온 인식 후보의 영역 번호. candidateRank와 함께 있거나 함께 null이다",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "1")
                Integer candidateRegionNo,
        @Schema(
                        description =
                                "이 항목이 온 인식 후보의 영역 안 순번. 사진 식사에서 후보를 고르거나 고친 항목만 있고, 더한 음식이나 사진 없는 식사는 null",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "1")
                Integer candidateRank) {

    static MealDetailItemResponse from(MealItem item) {
        return new MealDetailItemResponse(
                item.getFoodId(),
                item.getFoodName(),
                item.getAmount().grams(),
                item.isListed(),
                MealNutritionValueResponse.from(item.nutrition()),
                item.getCandidateRegionNo(),
                item.getCandidateRank());
    }
}
