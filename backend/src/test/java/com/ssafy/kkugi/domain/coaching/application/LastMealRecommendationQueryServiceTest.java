package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.ssafy.kkugi.domain.coaching.model.*;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.global.properties.LastMealProperties;
import java.time.*;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LastMealRecommendationQueryServiceTest {
    private static final LocalDate DATE = LocalDate.of(2026, 11, 4);
    private final LastMealRecommendationRepository recommendations =
            mock(LastMealRecommendationRepository.class);
    private final MealQueryService meals = mock(MealQueryService.class);
    private final LastMealProperties properties = mock(LastMealProperties.class);
    private final CoachingToday today = mock(CoachingToday.class);
    private final LastMealRecommendation row = mock(LastMealRecommendation.class);
    private final LastMealRecommendationQueryService service =
            new LastMealRecommendationQueryService(recommendations, meals, properties, today);

    @BeforeEach
    void setup() {
        when(today.now()).thenReturn(DATE.atTime(18, 0).atOffset(ZoneOffset.ofHours(9)));
        when(properties.startTime()).thenReturn(LocalTime.of(17, 0));
        when(recommendations.findByMemberIdAndRecommendationDate(1L, DATE))
                .thenReturn(Optional.of(row));
        when(row.getStatus()).thenReturn(LastMealRecommendationStatus.RECOMMENDED);
        when(row.getCreatedAt()).thenReturn(DATE.atTime(17, 1));
    }

    @Test
    void lunchRecordedAfterRecommendation_isHidden() {
        when(meals.hasMealRecordedSince(1L, DATE, DATE.atTime(17, 1))).thenReturn(true);
        assertThat(service.get(1L, DATE).hidden()).isTrue();
        verify(meals).hasMealRecordedSince(1L, DATE, DATE.atTime(17, 1));
    }

    @Test
    void lunchRecordedBeforeRecommendation_isVisible() {
        assertThat(service.get(1L, DATE).hidden()).isFalse();
        verify(meals).hasMealRecordedSince(1L, DATE, DATE.atTime(17, 1));
    }

    @Test
    void eveningMeal_isHidden() {
        when(meals.hasMealEatenAtOrAfter(1L, DATE.atTime(17, 0))).thenReturn(true);
        assertThat(service.get(1L, DATE).hidden()).isTrue();
    }

    @Test
    void noRecommendation_doesNotCheckRecordingTime() {
        when(recommendations.findByMemberIdAndRecommendationDate(1L, DATE))
                .thenReturn(Optional.empty());
        assertThat(service.get(1L, DATE).status()).isEqualTo(LastMealView.Status.NOT_READY);
        verify(meals, never()).hasMealRecordedSince(anyLong(), any(), any());
    }

    @Test
    void deletedTrigger_restoresVisibility() {
        when(meals.hasMealRecordedSince(1L, DATE, DATE.atTime(17, 1))).thenReturn(true, false);
        assertThat(service.get(1L, DATE).hidden()).isTrue();
        assertThat(service.get(1L, DATE).hidden()).isFalse();
    }
}
