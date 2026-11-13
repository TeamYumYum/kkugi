package com.ssafy.kkugi.domain.meal.presentation.dto.response;

import com.ssafy.kkugi.domain.meal.model.RecognitionCandidate;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 인식 후보 하나(REQ-MEAL-02). 한 인식 영역에 있는 음식의 대안 가운데 하나다. 신뢰도는 보내지 않는다(Q-MEAL-02).
 *
 * <p>음식 ID가 없으면 음식 목록에 없는 음식이라 양과 영양이 0이고, 화면에 "영양 정보 없음" 표시가 붙는다.
 */
public record RecognitionCandidateResponse(
        @Schema(
                        description = "영역 안의 후보 순번 1~3. 식사를 저장할 때 영역 번호와 함께 항목이 어느 후보에서 왔는지 보낸다",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "1")
                int rank,
        @Schema(
                        description = "음식 목록의 음식 ID. 인식 이름과 같은 음식이 목록에 없으면 null",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "1203")
                Long foodId,
        @Schema(
                        description = "음식 이름",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "쌀밥")
                String foodName,
        @Schema(
                        description = "추정한 양(g). 음식 목록의 기준 중량이며, 목록에 없는 음식은 0",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "210")
                int grams,
        @Schema(
                        description = "추정한 양의 영양. 목록에 없는 음식은 모두 0",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                NutritionResponse nutrition,
        @Schema(
                        description = "100그램당 영양. 회원이 양을 바꾸면 이 값으로 다시 계산해 보인다. 목록에 없는 음식은 모두 0",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                FoodNutritionResponse nutritionPer100g) {

    public static RecognitionCandidateResponse from(RecognitionCandidate candidate) {
        return new RecognitionCandidateResponse(
                candidate.getRank(),
                candidate.getFoodId(),
                candidate.getFoodName(),
                candidate.getAmount().grams(),
                NutritionResponse.from(candidate.nutrition()),
                FoodNutritionResponse.from(candidate.getNutritionPer100g()));
    }
}
