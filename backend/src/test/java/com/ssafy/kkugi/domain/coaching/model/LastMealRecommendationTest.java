package com.ssafy.kkugi.domain.coaching.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class LastMealRecommendationTest {
    private static final LocalDate DAY = LocalDate.of(2026, 11, 3);
    private static final LocalDateTime NOW = DAY.atTime(17, 0);

    private LastMealBasis basis(int intake) {
        return new LastMealBasis(
                new BigDecimal("2000"),
                new MacroRatio(new BigDecimal("40"), new BigDecimal("30"), new BigDecimal("30")),
                intake,
                new BigDecimal("185"),
                new BigDecimal("100"),
                new BigDecimal("45"));
    }

    private LastMealItem item(int grams) {
        return new LastMealItem(
                1L,
                "음식",
                grams,
                new BigDecimal("200"),
                new BigDecimal("10"),
                new BigDecimal("20"),
                new BigDecimal("5"),
                "부족한 영양을 채워요");
    }

    private LastMealRecommendation pending() {
        return LastMealRecommendation.firstAttemptFailed(1L, DAY, basis(1600), NOW.plusMinutes(10));
    }

    @Test
    void goalMet_requiresGoalMet() {
        assertThatThrownBy(() -> LastMealRecommendation.goalMet(1L, DAY, basis(1600)))
                .isInstanceOf(BusinessException.class);
        LastMealRecommendation result = LastMealRecommendation.goalMet(1L, DAY, basis(1800));
        assertThat(result.getStatus()).isEqualTo(LastMealRecommendationStatus.GOAL_MET);
        assertThat(result.getItem()).isNull();
        assertThatThrownBy(
                        () -> LastMealRecommendation.firstAttemptFailed(1L, DAY, basis(1800), NOW))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void recommended_acceptsAdjustedGramsAtFractionalBounds() {
        LastMealBasis basis =
                new LastMealBasis(
                        new BigDecimal("1999"),
                        new MacroRatio(
                                new BigDecimal("40"), new BigDecimal("30"), new BigDecimal("30")),
                        1600,
                        new BigDecimal("185"),
                        new BigDecimal("100"),
                        new BigDecimal("45"));
        for (String kcalPer100g : new String[] {"199.6", "66.4"}) {
            int grams =
                    basis.adjustGrams(
                                    new BigDecimal(kcalPer100g),
                                    kcalPer100g.equals("199.6") ? 400 : 100)
                            .orElseThrow();
            assertThat(grams).isEqualTo(300);
            LastMealItem adjusted =
                    new LastMealItem(
                            1L,
                            "음식",
                            grams,
                            new BigDecimal(kcalPer100g),
                            BigDecimal.ONE,
                            BigDecimal.ONE,
                            BigDecimal.ONE,
                            "부족한 영양을 채워요");
            assertThat(LastMealRecommendation.recommended(1L, DAY, basis, adjusted).getStatus())
                    .isEqualTo(LastMealRecommendationStatus.RECOMMENDED);
        }
    }

    @Test
    void recommended_rejectsOutOfRange() {
        assertThatThrownBy(
                        () -> LastMealRecommendation.recommended(1L, DAY, basis(1600), item(301)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> LastMealRecommendation.recommended(1L, DAY, basis(1600), item(99)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(
                        () -> LastMealRecommendation.recommended(1L, DAY, basis(1800), item(100)))
                .isInstanceOf(BusinessException.class);
        assertThat(LastMealRecommendation.recommended(1L, DAY, basis(1600), item(100)).getStatus())
                .isEqualTo(LastMealRecommendationStatus.RECOMMENDED);
        assertThat(LastMealRecommendation.recommended(1L, DAY, basis(1600), item(300)).getStatus())
                .isEqualTo(LastMealRecommendationStatus.RECOMMENDED);
    }

    @Test
    void retryLifecycle() {
        LastMealRecommendation result = pending();
        assertThat(result.getAttemptCount()).isEqualTo(1);
        for (int attempt = 2; attempt <= 4; attempt++) {
            LocalDateTime now = NOW.plusMinutes((attempt - 1) * 10L);
            result.failRetry(now, now.plusMinutes(10), 4);
            assertThat(result.getAttemptCount()).isEqualTo(attempt);
            assertThat(result.getStatus())
                    .isEqualTo(
                            attempt == 4
                                    ? LastMealRecommendationStatus.UNAVAILABLE
                                    : LastMealRecommendationStatus.RETRY_PENDING);
            if (attempt < 4) assertThat(result.getNextAttemptAt()).isEqualTo(now.plusMinutes(10));
        }
        assertThat(result.getNextAttemptAt()).isNull();
        assertThat(result.getItem()).isNull();
        assertThatThrownBy(() -> result.failRetry(NOW, NOW.plusMinutes(10), 4))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void recommendOnRetry() {
        LastMealRecommendation result = pending();
        LastMealBasis original = result.getBasis();
        assertThatThrownBy(() -> result.recommendOnRetry(item(301), NOW.plusMinutes(10)))
                .isInstanceOf(BusinessException.class);
        result.recommendOnRetry(item(150), NOW.plusMinutes(10));
        assertThat(result.getStatus()).isEqualTo(LastMealRecommendationStatus.RECOMMENDED);
        assertThat(result.getNextAttemptAt()).isNull();
        assertThat(result.getAttemptCount()).isEqualTo(2);
        assertThat(result.getItem().kcal()).isEqualTo(300);
        assertThat(result.getBasis()).isSameAs(original);
        assertThatThrownBy(() -> result.recommendOnRetry(item(150), NOW.plusMinutes(20)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> result.abandon(NOW)).isInstanceOf(BusinessException.class);
    }

    @Test
    void abandon() {
        LastMealRecommendation result = pending();
        result.abandon(NOW.plusMinutes(10));
        assertThat(result.getStatus()).isEqualTo(LastMealRecommendationStatus.UNAVAILABLE);
        assertThat(result.getNextAttemptAt()).isNull();
        assertThat(result.getAttemptCount()).isEqualTo(1);
        assertThatThrownBy(() -> result.abandon(NOW)).isInstanceOf(BusinessException.class);
    }

    @Test
    void markNotified_once() {
        LastMealRecommendation result =
                LastMealRecommendation.recommended(1L, DAY, basis(1600), item(150));
        assertThat(result.markNotified(NOW)).isTrue();
        assertThat(result.markNotified(NOW.plusMinutes(1))).isFalse();
        assertThat(result.getNotifiedAt()).isEqualTo(NOW);
        assertThat(LastMealRecommendation.goalMet(1L, DAY, basis(1800)).markNotified(NOW))
                .isFalse();
        assertThat(pending().markNotified(NOW)).isFalse();
    }
}
