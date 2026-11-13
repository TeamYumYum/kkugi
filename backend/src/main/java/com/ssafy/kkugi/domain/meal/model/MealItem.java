package com.ssafy.kkugi.domain.meal.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Embedded;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 한 식사에 담긴 음식 하나와 그 양. 식별자가 없는 값 객체이며, 식사를 고치면 항목 목록 전체를 새 값으로 바꾼다.
 *
 * <p>음식 목록에 있는 음식은 음식 ID와 저장할 때의 이름·100그램당 영양을 보관한다. 목록에 없는 음식은 회원이 입력한 이름만 받고, 양과 100그램당 영양은
 * 0이다(Q-MEAL-07). 화면의 "영양 정보 없음" 표시는 값이 아니라 {@link #isListed()}로 구분한다.
 *
 * <p>사진 식사에서 인식 후보로부터 온 항목은 그 후보의 영역 번호와 순번을 남긴다. 후보에 없던 음식을 더한 항목에는 둘 다 없다(모델 1.2). 그 후보가 식사의 사진
 * 인식에 있는지는 식사가 확인한다.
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

    /** 이 항목이 온 인식 후보의 영역 번호. 후보 순번과 함께 있거나 함께 없다(S15P31E101-660). */
    @Column(name = "candidate_region_no")
    private Integer candidateRegionNo;

    /** 이 항목이 온 인식 후보의 영역 안 순번. 후보에서 오지 않았으면 없다. */
    @Column(name = "candidate_rank")
    private Integer candidateRank;

    private MealItem(
            Long foodId, String foodName, FoodAmount amount, NutritionPer100g nutritionPer100g) {
        this.foodId = foodId;
        this.foodName = normalizeName(foodName);
        this.amount = amount;
        this.nutritionPer100g = nutritionPer100g;
    }

    /** 음식 목록에 있는 음식. 이름과 100그램당 영양은 저장할 때의 값이고, 양은 1g 이상이다(Q-MEAL-03). */
    public static MealItem ofFood(
            long foodId, String foodName, NutritionPer100g nutritionPer100g, FoodAmount amount) {
        if (Objects.requireNonNull(amount, "amount").isZero()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, FoodAmount.RANGE_MESSAGE);
        }
        return new MealItem(
                foodId,
                foodName,
                amount,
                Objects.requireNonNull(nutritionPer100g, "nutritionPer100g"));
    }

    /** 음식 목록에 없는 음식. 이름만 받고 양과 100그램당 영양은 0이다(Q-MEAL-07). */
    public static MealItem unlisted(String foodName) {
        return new MealItem(null, foodName, FoodAmount.ZERO, NutritionPer100g.ZERO);
    }

    /**
     * 같은 음식과 양으로, 영역 {@code regionNo}의 인식 후보 {@code rank}에서 온 항목. 그 후보가 식사의 사진 인식에 있는지는 식사가 확인한다.
     */
    public MealItem fromCandidate(int regionNo, int rank) {
        MealItem item = new MealItem(foodId, foodName, amount, nutritionPer100g);
        item.candidateRegionNo = regionNo;
        item.candidateRank = rank;
        return item;
    }

    /** 이 항목의 영양. 음식 목록에 없는 음식은 0이다. */
    public Nutrition nutrition() {
        return nutritionPer100g.amountFor(amount);
    }

    /** 인식 후보에서 온 항목인지. */
    public boolean isFromCandidate() {
        return candidateRank != null;
    }

    /** 음식 목록에 있는 음식인지. 아니면 화면에 "영양 정보 없음" 표시가 붙는다. */
    public boolean isListed() {
        return foodId != null;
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
                && Objects.equals(nutritionPer100g, other.nutritionPer100g)
                && Objects.equals(candidateRegionNo, other.candidateRegionNo)
                && Objects.equals(candidateRank, other.candidateRank);
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                foodId, foodName, amount, nutritionPer100g, candidateRegionNo, candidateRank);
    }
}
