package com.ssafy.kkugi.domain.meal.presentation.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.ssafy.kkugi.domain.meal.application.MealItemCommand;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * 식사 항목 하나. 음식 목록의 음식은 {@code foodId}와 {@code grams}만, 목록에 없는 음식은 {@code foodName}만 보낸다. 조합과 음식 제공
 * 여부는 서버가 확인한다.
 *
 * <p>Jackson 기본 설정은 정수 필드에 온 소수를 오류 없이 자르므로(150.5 -> 150), 음식 ID와 양은 소수로 받아 정확한 정수인지 여기서 확인한다(모델
 * 1.1 "150.5g -> 저장되지 않는다"). 값이 같은 150.0은 150으로 받는다.
 */
public record MealItemRequest(
        @Schema(
                        description =
                                "사진 식사에서 이 항목이 온 후보의 영역 번호. candidateRank와 함께 보내고, 후보에 없던 항목이면 둘 다 생략한다",
                        implementation = Integer.class,
                        nullable = true,
                        minimum = "1",
                        example = "1")
                @Min(1)
                BigDecimal candidateRegionNo,
        @Schema(
                        description = "사진 식사에서 이 항목이 온 영역 안의 후보 순번. 후보에 없던 항목이면 생략한다",
                        implementation = Integer.class,
                        nullable = true,
                        minimum = "1",
                        maximum = "3",
                        example = "1")
                @Min(1)
                @Max(3)
                BigDecimal candidateRank,
        @Schema(
                        description = "음식 목록의 음식 ID. 보내면 grams도 보내고 foodName은 보내지 않는다",
                        implementation = Long.class,
                        nullable = true,
                        example = "7")
                @Min(1)
                BigDecimal foodId,
        @Schema(
                        description = "양(그램). 음식 목록의 음식에만 보내며 1 이상 5000 이하의 정수",
                        implementation = Integer.class,
                        nullable = true,
                        minimum = "1",
                        maximum = "5000",
                        example = "210")
                @Min(1)
                @Max(5000)
                BigDecimal grams,
        @Schema(
                        description = "음식 목록에 없는 음식의 이름. 이때는 이것만 보낸다. 앞뒤 공백을 지운 뒤 1자 이상 50자 이하",
                        nullable = true,
                        example = "할머니 손만두")
                @Size(min = 1, max = 50)
                String foodName) {

    public MealItemRequest {
        foodName = foodName == null ? null : foodName.strip();
    }

    @AssertTrue(message = "음식 항목은 음식 ID와 양을 함께 보내거나 음식 이름만 보내야 한다")
    @JsonIgnore
    @Schema(hidden = true)
    public boolean isValidShape() {
        return foodId != null
                ? grams != null && foodName == null
                : grams == null && foodName != null;
    }

    @AssertTrue(message = "인식 후보의 영역 번호와 순번은 함께 보내거나 함께 생략해야 한다")
    @JsonIgnore
    @Schema(hidden = true)
    public boolean isCandidatePaired() {
        return (candidateRegionNo == null) == (candidateRank == null);
    }

    @AssertTrue(message = "음식 ID와 양과 후보 영역 번호·순번은 정수여야 한다")
    @JsonIgnore
    @Schema(hidden = true)
    public boolean isIntegralValues() {
        return isIntegral(foodId)
                && isIntegral(grams)
                && isIntegral(candidateRegionNo)
                && isIntegral(candidateRank);
    }

    private static boolean isIntegral(BigDecimal value) {
        return value == null || value.stripTrailingZeros().scale() <= 0;
    }

    public MealItemCommand toCommand() {
        return new MealItemCommand(
                candidateRegionNo == null ? null : exactRank(candidateRegionNo),
                candidateRank == null ? null : exactRank(candidateRank),
                foodId == null ? null : exactLong(foodId),
                grams == null ? null : exactInt(grams),
                foodName);
    }

    private static long exactLong(BigDecimal value) {
        try {
            return value.longValueExact();
        } catch (ArithmeticException e) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "음식 ID는 정수여야 한다");
        }
    }

    private static int exactInt(BigDecimal value) {
        try {
            return value.intValueExact();
        } catch (ArithmeticException e) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "양은 1g 이상 5000g 이하의 정수여야 한다");
        }
    }

    private static int exactRank(BigDecimal value) {
        try {
            return value.intValueExact();
        } catch (ArithmeticException e) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "인식 후보의 영역 번호와 순번은 정수여야 한다");
        }
    }
}
