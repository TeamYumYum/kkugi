package com.ssafy.kkugi.domain.meal.presentation.dto.response;

import com.ssafy.kkugi.domain.growth.application.GrowthBadge;
import com.ssafy.kkugi.domain.meal.application.MealView;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.domain.meal.model.Nutrition;
import com.ssafy.kkugi.global.response.NewBadgeResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

/** 식사 하나의 현재 값. 영양 값의 소수 자릿수는 계약이 아니다. */
public record MealResponse(
        @Schema(description = "식사 ID", requiredMode = Schema.RequiredMode.REQUIRED, example = "42")
                long id,
        @Schema(
                        description = "폰이 만든 식사 ID(UUID)",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "0b7e3c2a-5f1d-4c8e-9a6b-2d4f8e1c7a90")
                String clientUuid,
        @Schema(
                        description = "지금 적용된 저장 순번. 보낸 순번보다 크면 더 새 내용이 이미 적용되어 있다",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "1")
                int clientRevision,
        @Schema(
                        description = "수정·삭제 때 If-Match로 보내는 행 버전",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "0")
                long version,
        @Schema(
                        description = "식사한 시각(한국 시간, +09:00)",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "2026-10-20T12:30:00+09:00")
                OffsetDateTime eatenAt,
        @Schema(description = "식사 구분", requiredMode = Schema.RequiredMode.REQUIRED)
                MealType mealType,
        @Schema(description = "음식 항목. 저장한 순서대로", requiredMode = Schema.RequiredMode.REQUIRED)
                List<MealItemResponse> items,
        @Schema(
                        description = "항목 영양의 합. 음식 목록에 없는 음식은 0이다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                MealNutritionResponse totalNutrition,
        @Schema(
                        description =
                                "사진과 원본 인식. 사진으로 기록하지 않은 식사면 null이다. 응답에는 늘 들어 있지만, 생성 타입이 null을"
                                        + " 받도록 필수로 표시하지 않는다(springdoc이 참조 스키마의 nullable을 표현하지 못한다)",
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                MealPhotoResponse photo,
        @Schema(
                        description =
                                "이 기록으로 받은 첫 기록 뱃지. 새 저장과 재전송 모두 같은 목록이고, 받은 것이 없으면 빈 목록이다. 누적 뱃지는 담지 않는다. 칸의 모양은 성장 요약의 뱃지와 같다",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<NewBadgeResponse> newBadges) {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    public static MealResponse from(MealView meal, List<GrowthBadge> newBadges) {
        return new MealResponse(
                meal.id(),
                meal.clientUuid(),
                meal.clientRevision(),
                meal.version(),
                meal.eatenAt().atZone(SEOUL).toOffsetDateTime(),
                meal.mealType(),
                meal.items().stream().map(MealItemResponse::from).toList(),
                MealNutritionResponse.from(meal.totalNutrition()),
                MealPhotoResponse.from(meal.photo()),
                newBadges.stream().map(NewBadgeResponse::from).toList());
    }

    /** 음식 항목 하나. 음식 목록에 없는 음식은 음식 ID가 없고 양과 영양이 0이다. */
    public record MealItemResponse(
            @Schema(
                            description = "음식 목록의 음식 ID. 목록에 없는 음식이면 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    Long foodId,
            @Schema(
                            description = "음식 이름",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "할머니 손만두")
                    String foodName,
            @Schema(
                            description = "양(그램). 목록에 없는 음식은 0",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "0")
                    int grams,
            @Schema(
                            description = "음식 목록에 있는 음식인지. false면 화면에 영양 정보 없음을 표시한다",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    boolean listed,
            @Schema(description = "이 항목의 영양", requiredMode = Schema.RequiredMode.REQUIRED)
                    MealNutritionResponse nutrition,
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

        static MealItemResponse from(MealItem item) {
            return new MealItemResponse(
                    item.getFoodId(),
                    item.getFoodName(),
                    item.getAmount().grams(),
                    item.isListed(),
                    MealNutritionResponse.from(item.nutrition()),
                    item.getCandidateRegionNo(),
                    item.getCandidateRank());
        }
    }

    /** 영양 네 값. 칼로리는 정수, 나머지는 소수 첫째 자리 그램이다(Q-MEAL-19). */
    public record MealNutritionResponse(
            @Schema(
                            description = "칼로리(kcal)",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "0")
                    BigDecimal kcal,
            @Schema(
                            description = "탄수화물(g)",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "0")
                    BigDecimal carbohydrateG,
            @Schema(
                            description = "단백질(g)",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "0")
                    BigDecimal proteinG,
            @Schema(
                            description = "지방(g)",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "0")
                    BigDecimal fatG) {

        static MealNutritionResponse from(Nutrition nutrition) {
            return new MealNutritionResponse(
                    nutrition.kcal(),
                    nutrition.carbohydrateG(),
                    nutrition.proteinG(),
                    nutrition.fatG());
        }
    }
}
