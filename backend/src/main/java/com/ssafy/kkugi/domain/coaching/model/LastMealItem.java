package com.ssafy.kkugi.domain.coaching.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;
import java.math.RoundingMode;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 음식 목록의 시점 값으로 영양을 계산하는 추천 항목(REQ-COACH-08, S15P31E101-474). */
@Embeddable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LastMealItem {
    @Column(name = "food_id")
    private Long foodId;

    @Column(name = "food_name", length = 255)
    private String foodName;

    @Column(name = "grams")
    private int grams;

    @Column(name = "kcal_per_100g", precision = 8, scale = 2)
    private BigDecimal kcalPer100g;

    @Column(name = "carb_per_100g", precision = 8, scale = 2)
    private BigDecimal carbPer100g;

    @Column(name = "protein_per_100g", precision = 8, scale = 2)
    private BigDecimal proteinPer100g;

    @Column(name = "fat_per_100g", precision = 8, scale = 2)
    private BigDecimal fatPer100g;

    @Column(name = "reason", length = 200)
    private String reason;

    @jakarta.persistence.Transient private Integer count;

    /** 음식과 권장 양, 100g당 영양, 이유를 보관한다(REQ-COACH-08, S15P31E101-474). */
    public LastMealItem(
            Long foodId,
            String foodName,
            int grams,
            BigDecimal kcalPer100g,
            BigDecimal carbPer100g,
            BigDecimal proteinPer100g,
            BigDecimal fatPer100g,
            String reason) {
        if (foodId == null
                || foodId <= 0
                || foodName == null
                || foodName.isBlank()
                || foodName.length() > 255
                || grams < 1
                || invalid(kcalPer100g)
                || invalid(carbPer100g)
                || invalid(proteinPer100g)
                || invalid(fatPer100g)
                || reason == null
                || reason.isBlank()
                || reason.length() > 200) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
        this.foodId = foodId;
        this.foodName = foodName;
        this.grams = grams;
        this.kcalPer100g = kcalPer100g;
        this.carbPer100g = carbPer100g;
        this.proteinPer100g = proteinPer100g;
        this.fatPer100g = fatPer100g;
        this.reason = reason;
    }

    /** 달걀 개수와 업체 제품 한 개를 시점 값에 포함한다(S15P31E101-583). */
    public LastMealItem withCount(Integer count) {
        if (count != null && count < 1) throw new BusinessException(ErrorCode.INVALID_INPUT);
        this.count = count;
        return this;
    }

    private static boolean invalid(BigDecimal value) {
        return value == null || value.signum() < 0;
    }

    private BigDecimal portion(BigDecimal value, int scale) {
        return value.multiply(BigDecimal.valueOf(grams))
                .movePointLeft(2)
                .setScale(scale, RoundingMode.HALF_UP);
    }

    /** 반올림하지 않은 권장 양의 칼로리다. 범위 검사는 이 값으로 해서 양 조정과 같은 기준을 쓴다(REQ-COACH-08, S15P31E101-474 리뷰 U1). */
    public BigDecimal exactKcal() {
        return kcalPer100g.multiply(BigDecimal.valueOf(grams)).movePointLeft(2);
    }

    /** 권장 양의 정수 칼로리를 계산한다(REQ-COACH-08, S15P31E101-474). */
    public int kcal() {
        return portion(kcalPer100g, 0).intValueExact();
    }

    /** 권장 양의 탄수화물 g을 계산한다(REQ-COACH-08, S15P31E101-474). */
    public BigDecimal carbG() {
        return portion(carbPer100g, 1);
    }

    /** 권장 양의 단백질 g을 계산한다(REQ-COACH-08, S15P31E101-474). */
    public BigDecimal proteinG() {
        return portion(proteinPer100g, 1);
    }

    /** 권장 양의 지방 g을 계산한다(REQ-COACH-08, S15P31E101-474). */
    public BigDecimal fatG() {
        return portion(fatPer100g, 1);
    }
}
