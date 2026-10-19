package com.ssafy.kkugi.domain.meal.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Embedded;
import java.util.Objects;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 한 식사에 담긴 음식 하나와 그 양. 식별자가 없는 값 객체이며, 식사를 고치면 항목 목록 전체를 새 값으로 바꾼다.
 *
 * <p>음식 목록에 있는 음식은 음식 ID와 저장할 때의 이름·100그램당 영양을 보관한다. 목록에 없는 음식은 회원이 입력한 이름과 양만 있고 영양이
 * 없다(Q-MEAL-07).
 */
@Embeddable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MealItem {

    static final int NAME_MAX_LENGTH = 50;

    @Column(name = "food_id")
    private Long foodId;

    @Column(name = "food_name", nullable = false, length = NAME_MAX_LENGTH)
    private String foodName;

    @Embedded private FoodAmount amount;

    @Embedded private NutritionPer100g nutritionPer100g;

    private MealItem(
            Long foodId, String foodName, FoodAmount amount, NutritionPer100g nutritionPer100g) {
        this.foodId = foodId;
        this.foodName = normalizeName(foodName);
        this.amount = Objects.requireNonNull(amount, "amount");
        this.nutritionPer100g = nutritionPer100g;
    }

    /** 음식 목록에 있는 음식. 이름과 100그램당 영양은 저장할 때의 값이다. */
    public static MealItem ofFood(
            long foodId, String foodName, NutritionPer100g nutritionPer100g, FoodAmount amount) {
        return new MealItem(
                foodId,
                foodName,
                amount,
                Objects.requireNonNull(nutritionPer100g, "nutritionPer100g"));
    }

    /** 음식 목록에 없는 음식. 이름과 양만 있다. */
    public static MealItem unlisted(String foodName, FoodAmount amount) {
        return new MealItem(null, foodName, amount, null);
    }

    /** 이 항목의 영양. 음식 목록에 없는 음식이면 비어 있다. */
    public Optional<Nutrition> nutrition() {
        return Optional.ofNullable(nutritionPer100g).map(per100g -> per100g.amountFor(amount));
    }

    private static String normalizeName(String name) {
        String trimmed = name == null ? "" : name.strip();
        if (trimmed.isEmpty() || trimmed.length() > NAME_MAX_LENGTH) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT, "음식 이름은 1자 이상 " + NAME_MAX_LENGTH + "자 이하여야 한다");
        }
        return trimmed;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof MealItem other)) {
            return false;
        }
        return Objects.equals(foodId, other.foodId)
                && Objects.equals(foodName, other.foodName)
                && Objects.equals(amount, other.amount)
                && Objects.equals(nutritionPer100g, other.nutritionPer100g);
    }

    @Override
    public int hashCode() {
        return Objects.hash(foodId, foodName, amount, nutritionPer100g);
    }
}
