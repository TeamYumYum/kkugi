package com.ssafy.kkugi.domain.meal.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Embedded;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 인식 후보 하나(모델 1.2). 한 인식 영역에 있는 음식의 대안 가운데 하나이며, 만든 뒤 바뀌지 않는다(S15P31E101-660).
 *
 * <p>모델이 알려 준 이름과 글자가 정확히 같은 음식이 음식 목록에 있으면 그 음식의 ID, 이름, 입력 기본 양, 100그램당 영양을 시점 값으로 보관한다. 없으면 목록에
 * 없는 음식이 되어 이름만 있고 양과 영양은 0이다(모델 1.1). 모델이 보낸 분류 코드와 신뢰도는 원본 결과로 남기며, 신뢰도는 회원에게 보내지 않는다(Q-MEAL-02).
 *
 * <p>값은 인식 서버의 응답에서 오므로 규칙을 어기면 계약 위반으로 보고 {@link IllegalArgumentException}을 던진다.
 */
@Embeddable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecognitionCandidate {

    static final int MAX_RANK = 3;
    static final int CODE_MAX_LENGTH = 30;
    static final int CONFIDENCE_SCALE = 4;

    /** 이 후보가 속한 영역의 번호. 사진 인식 애그리거트가 영역에 넣을 때 정한다. 영역의 상자도 함께 둔다. */
    @Column(name = "region_no", nullable = false)
    private int regionNo = RecognitionRegion.WHOLE_PHOTO;

    @Embedded private RegionBox box;

    /** 영역 안의 확률 순위. 1이 가장 높다. 식사를 저장할 때 항목이 어느 후보에서 왔는지 영역 번호와 이 값으로 가리킨다. */
    @Column(name = "candidate_rank", nullable = false)
    private int rank;

    /** 모델의 음식 분류 코드. Meal은 쓰지 않고 재학습 라벨을 대응시킬 때 쓴다. */
    @Column(name = "model_food_code", nullable = false, length = CODE_MAX_LENGTH)
    private String modelFoodCode;

    @Column(name = "confidence", nullable = false, precision = 5, scale = CONFIDENCE_SCALE)
    private BigDecimal confidence;

    @Column(name = "food_id")
    private Long foodId;

    /** 음식 이름. 목록에 있는 음식이면 그 이름이고, 이름이 정확히 같아야 찾으므로 모델이 알려 준 이름과도 같다. */
    @Column(name = "food_name", nullable = false, length = MealItem.NAME_MAX_LENGTH)
    private String foodName;

    /** 입력 기본 양. 검증된 제공량이 없으면 100g이며 목록에 없는 음식은 0이다. */
    @Embedded private FoodAmount amount;

    @Embedded private NutritionPer100g nutritionPer100g;

    private RecognitionCandidate(
            int rank,
            String modelFoodCode,
            BigDecimal confidence,
            Long foodId,
            String foodName,
            FoodAmount amount,
            NutritionPer100g nutritionPer100g) {
        if (rank < 1 || rank > MAX_RANK) {
            throw new IllegalArgumentException("후보 순위는 1 이상 " + MAX_RANK + " 이하여야 한다");
        }
        this.rank = rank;
        this.modelFoodCode = requireCode(modelFoodCode);
        this.confidence = requireConfidence(confidence);
        this.foodId = foodId;
        this.foodName = requireName(foodName);
        this.amount = amount;
        this.nutritionPer100g = nutritionPer100g;
    }

    /** 음식 목록에서 이름이 같은 음식을 찾은 후보. 검증된 제공량이 없으면 100g을 입력 기본값으로 쓴다. 사진에서 양을 추정하지 않는다. */
    public static RecognitionCandidate listed(
            int rank, String modelFoodCode, BigDecimal confidence, Food food) {
        Objects.requireNonNull(food, "food");
        return new RecognitionCandidate(
                rank,
                modelFoodCode,
                confidence,
                Objects.requireNonNull(food.getId(), "food.id"),
                food.getName(),
                new FoodAmount(food.initialAmountGrams()),
                food.getNutritionPer100g());
    }

    /** 음식 목록에 같은 이름이 없는 후보. 이름만 있고 양과 100그램당 영양은 0이다. */
    public static RecognitionCandidate unlisted(
            int rank, String modelFoodCode, BigDecimal confidence, String foodName) {
        return new RecognitionCandidate(
                rank,
                modelFoodCode,
                confidence,
                null,
                foodName,
                FoodAmount.ZERO,
                NutritionPer100g.ZERO);
    }

    /** 보관한 멱등 응답에서 후보를 다시 만들 때 쓴다. */
    public static RecognitionCandidate fromStored(
            int rank,
            String modelFoodCode,
            BigDecimal confidence,
            Long foodId,
            String foodName,
            FoodAmount amount,
            NutritionPer100g nutritionPer100g) {
        return new RecognitionCandidate(
                rank, modelFoodCode, confidence, foodId, foodName, amount, nutritionPer100g);
    }

    /** 같은 값으로 영역 {@code regionNo}에 넣은 후보. 사진 인식 애그리거트만 부른다. */
    RecognitionCandidate placedIn(int regionNo, RegionBox box) {
        RecognitionCandidate placed =
                new RecognitionCandidate(
                        rank,
                        modelFoodCode,
                        confidence,
                        foodId,
                        foodName,
                        amount,
                        nutritionPer100g);
        placed.regionNo = regionNo;
        placed.box = box;
        return placed;
    }

    /** 입력 기본 양의 영양. 칼로리는 정수, 나머지는 소수 첫째 자리로 한 번 반올림한다(Q-MEAL-19). 목록에 없는 음식은 0이다. */
    public Nutrition nutrition() {
        return nutritionPer100g.amountFor(amount);
    }

    /** 음식 목록에 있는 음식인지. 아니면 화면에 "영양 정보 없음" 표시가 붙는다. */
    public boolean isListed() {
        return foodId != null;
    }

    private static String requireCode(String code) {
        if (code == null || code.isBlank() || code.length() > CODE_MAX_LENGTH) {
            throw new IllegalArgumentException("모델 분류 코드는 1자 이상 " + CODE_MAX_LENGTH + "자 이하여야 한다");
        }
        return code;
    }

    private static BigDecimal requireConfidence(BigDecimal confidence) {
        if (confidence == null
                || confidence.signum() < 0
                || confidence.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("신뢰도는 0 이상 1 이하여야 한다");
        }
        return confidence.setScale(CONFIDENCE_SCALE, RoundingMode.HALF_UP);
    }

    // 이름은 음식 목록과 글자가 정확히 같아야 찾으므로 공백을 지우지 않고 그대로 둔다
    private static String requireName(String name) {
        if (name == null || name.isBlank() || name.length() > MealItem.NAME_MAX_LENGTH) {
            throw new IllegalArgumentException(
                    "후보 음식 이름은 1자 이상 " + MealItem.NAME_MAX_LENGTH + "자 이하여야 한다");
        }
        return name;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof RecognitionCandidate other)) {
            return false;
        }
        return regionNo == other.regionNo
                && rank == other.rank
                && Objects.equals(box, other.box)
                && Objects.equals(modelFoodCode, other.modelFoodCode)
                && Objects.equals(confidence, other.confidence)
                && Objects.equals(foodId, other.foodId)
                && Objects.equals(foodName, other.foodName)
                && Objects.equals(amount, other.amount)
                && Objects.equals(nutritionPer100g, other.nutritionPer100g);
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                regionNo,
                box,
                rank,
                modelFoodCode,
                confidence,
                foodId,
                foodName,
                amount,
                nutritionPer100g);
    }
}
