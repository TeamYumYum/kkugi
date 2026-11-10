package com.ssafy.kkugi.domain.coaching.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

/** 배치 0번과 다시 추천 번호별 음식 순서를 보관한다(S15P31E101-583). */
@Entity
@Table(
        name = "last_meal_recommendation_item",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_last_meal_item_recommendation_refresh_seq",
                        columnNames = {"recommendation_id", "refresh_no", "seq"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LastMealRecommendationItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "recommendation_id", nullable = false)
    private Long recommendationId;

    @Column(name = "refresh_no", nullable = false)
    private int refreshNo;

    @Column(name = "seq", nullable = false)
    private int seq;

    @Column(name = "food_id", nullable = false)
    private Long foodId;

    @Column(name = "food_name", nullable = false, length = 255)
    private String foodName;

    @Column(nullable = false)
    private int grams;

    @Column(name = "kcal_per_100g", nullable = false, precision = 8, scale = 2)
    private BigDecimal kcal;

    @Column(name = "carb_per_100g", nullable = false, precision = 8, scale = 2)
    private BigDecimal carb;

    @Column(name = "protein_per_100g", nullable = false, precision = 8, scale = 2)
    private BigDecimal protein;

    @Column(name = "fat_per_100g", nullable = false, precision = 8, scale = 2)
    private BigDecimal fat;

    @Column(name = "`count`")
    private Integer count;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public LastMealRecommendationItem(
            Long recommendationId, int refreshNo, int seq, LastMealItem item) {
        if (recommendationId == null
                || recommendationId < 1
                || refreshNo < 0
                || seq < 0
                || item == null) throw new IllegalArgumentException("추천 항목의 부모와 순번이 필요합니다");
        this.recommendationId = recommendationId;
        this.refreshNo = refreshNo;
        this.seq = seq;
        this.foodId = item.getFoodId();
        this.foodName = item.getFoodName();
        this.grams = item.getGrams();
        this.kcal = item.getKcalPer100g();
        this.carb = item.getCarbPer100g();
        this.protein = item.getProteinPer100g();
        this.fat = item.getFatPer100g();
        this.count = item.getCount();
    }

    public LastMealItem snapshot(String reason) {
        return new LastMealItem(foodId, foodName, grams, kcal, carb, protein, fat, reason)
                .withCount(count);
    }
}
