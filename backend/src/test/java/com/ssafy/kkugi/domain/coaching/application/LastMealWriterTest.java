package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.ssafy.kkugi.domain.coaching.model.*;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.global.properties.LastMealProperties;
import java.math.BigDecimal;
import java.time.*;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class LastMealWriterTest {
    @Test
    void sameRecommendationPassesMarkNotifiedTwiceButNotifiesOnce() {
        var date = LocalDate.of(2026, 11, 3);
        var now = date.atTime(17, 0);
        var goals = mock(DailyGoalRepository.class);
        var recommendations = mock(LastMealRecommendationRepository.class);
        var meals = mock(MealQueryService.class);
        var notifier = mock(LastMealNotifier.class);
        var properties =
                new LastMealProperties(LocalTime.of(17, 0), Duration.ofMinutes(10), 4, 30, 1000);
        var today =
                new CoachingToday(
                        Clock.fixed(
                                now.atZone(ZoneId.of("Asia/Seoul")).toInstant(), ZoneOffset.UTC));
        var writer =
                new LastMealWriter(
                        goals,
                        recommendations,
                        meals,
                        notifier,
                        properties,
                        today,
                        mock(LastMealComboStore.class),
                        mock(LastMealRecommendationItemRepository.class),
                        mock(LastMealRefreshPageRepository.class));
        var basis =
                new LastMealBasis(
                        new BigDecimal("2000"),
                        new MacroRatio(
                                new BigDecimal("40"), new BigDecimal("30"), new BigDecimal("30")),
                        1600,
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        BigDecimal.ZERO);
        var item =
                new LastMealItem(
                        10L,
                        "추천 음식",
                        100,
                        new BigDecimal("200"),
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        "영양을 채워 봐요.");
        var recommendation = spy(LastMealRecommendation.recommended(1L, date, basis, item));
        when(goals.findForUpdate(1L, date)).thenReturn(Optional.of(mock(DailyGoal.class)));
        // 존재 확인에서 끝내지 않고 같은 객체를 두 번 저장 경로로 보내 markNotified의 한 번 보장을 확인한다.
        when(recommendations.findForUpdate(1L, date)).thenReturn(Optional.empty());
        writer.create(recommendation);
        writer.create(recommendation);
        verify(recommendations, times(2)).saveAndFlush(recommendation);
        verify(recommendation, times(2)).markNotified(now);
        verify(notifier, times(1)).notifyRecommendation(1L, date, "추천 음식", false);
        assertThat(recommendation.getNotifiedAt()).isEqualTo(now);
    }
}
