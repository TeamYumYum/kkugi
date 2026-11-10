package com.ssafy.kkugi.domain.coaching.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

/** 성공한 다시 추천의 불변 시점 값이다(S15P31E101-513 D1). */
@Entity
@Table(
        name = "last_meal_refresh_page",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_last_meal_refresh_page_recommendation_id_refresh_no",
                        columnNames = {"recommendation_id", "refresh_no"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LastMealRefreshPage {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "recommendation_id", nullable = false)
    private Long recommendationId;

    @Column(name = "refresh_no", nullable = false)
    private int refreshNo;

    @Embedded private LastMealBasis basis;
    @Embedded private LastMealDetails details = new LastMealDetails();

    @Embedded
    @AttributeOverrides({
        @AttributeOverride(name = "foodId", column = @Column(name = "food_id", nullable = false)),
        @AttributeOverride(
                name = "foodName",
                column = @Column(name = "food_name", nullable = false, length = 255)),
        @AttributeOverride(name = "grams", column = @Column(name = "grams", nullable = false)),
        @AttributeOverride(
                name = "kcalPer100g",
                column =
                        @Column(
                                name = "kcal_per_100g",
                                nullable = false,
                                precision = 8,
                                scale = 2)),
        @AttributeOverride(
                name = "carbPer100g",
                column =
                        @Column(
                                name = "carb_per_100g",
                                nullable = false,
                                precision = 8,
                                scale = 2)),
        @AttributeOverride(
                name = "proteinPer100g",
                column =
                        @Column(
                                name = "protein_per_100g",
                                nullable = false,
                                precision = 8,
                                scale = 2)),
        @AttributeOverride(
                name = "fatPer100g",
                column =
                        @Column(name = "fat_per_100g", nullable = false, precision = 8, scale = 2)),
        @AttributeOverride(
                name = "reason",
                column = @Column(name = "reason", nullable = false, length = 200))
    })
    private LastMealItem item;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /** 조합 합계와 미달 정보를 장에 보관한다(S15P31E101-583). */
    public static LastMealRefreshPage ofCombo(
            Long recommendationId, int refreshNo, LastMealBasis basis, LastMealCombo combo) {
        if (recommendationId == null
                || recommendationId < 1
                || refreshNo < 1
                || basis == null
                || basis.isGoalMet()
                || combo == null)
            throw new com.ssafy.kkugi.global.error.BusinessException(
                    com.ssafy.kkugi.global.error.ErrorCode.INVALID_INPUT);
        var page = new LastMealRefreshPage();
        page.recommendationId = recommendationId;
        page.refreshNo = refreshNo;
        page.basis = basis;
        page.item = combo.first();
        page.details = new LastMealDetails(combo);
        return page;
    }

    /** 항목의 열량 범위를 확인하고 성공한 장을 만든다(S15P31E101-513 D1). */
    public LastMealRefreshPage(
            Long recommendationId, int refreshNo, LastMealBasis basis, LastMealItem item) {
        if (recommendationId == null
                || recommendationId <= 0
                || refreshNo < 1
                || basis == null
                || basis.isGoalMet()
                || item == null
                || !basis.recommendableKcalRange().contains(item.exactKcal()))
            throw new com.ssafy.kkugi.global.error.BusinessException(
                    com.ssafy.kkugi.global.error.ErrorCode.INVALID_INPUT);
        this.recommendationId = recommendationId;
        this.refreshNo = refreshNo;
        this.basis = basis;
        this.item = item;
    }
}
