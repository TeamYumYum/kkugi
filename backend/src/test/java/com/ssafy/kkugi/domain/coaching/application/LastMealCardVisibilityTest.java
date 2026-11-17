package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.ssafy.kkugi.domain.meal.model.Meal;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealRepository;
import com.ssafy.kkugi.domain.meal.model.MealType;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

/** 숨김 판정을 실제 Meal 공개 조회와 DB로 확인한다(S15P31E101-759 T5-T8). */
@SpringBootTest
@Transactional
class LastMealCardVisibilityTest {
    private static final LocalDate DATE = LocalDate.of(2026, 11, 17);
    private static final long MEMBER = 9759L;
    @Autowired LastMealRecommendationQueryService service;
    @Autowired MealRepository meals;
    @MockitoBean CoachingToday today;

    @BeforeEach
    void setup() {
        when(today.now()).thenReturn(DATE.atTime(19, 0).atOffset(ZoneOffset.ofHours(9)));
    }

    @Test
    void cardMealAtElevenHidesRecommendation() {
        record(11, true);
        assertThat(service.get(MEMBER, DATE).hidden()).isTrue();
    }

    @Test
    void deletingCardMealShowsRecommendationAgain() {
        Meal meal = record(11, true);
        assertThat(service.get(MEMBER, DATE).hidden()).isTrue();
        meal.delete(DATE.atTime(19, 0));
        meals.saveAndFlush(meal);
        assertThat(service.get(MEMBER, DATE).hidden()).isFalse();
    }

    @Test
    void ordinaryLunchAtNoonDoesNotHideRecommendation() {
        record(12, false);
        assertThat(service.get(MEMBER, DATE).hidden()).isFalse();
    }

    @Test
    void ordinaryMealAtEighteenStillHidesRecommendation() {
        record(18, false);
        assertThat(service.get(MEMBER, DATE).hidden()).isTrue();
    }

    private Meal record(int hour, boolean card) {
        return meals.saveAndFlush(
                Meal.record(
                        UUID.randomUUID().toString(),
                        MEMBER,
                        1,
                        DATE.atTime(hour, 0),
                        MealType.LUNCH,
                        List.of(MealItem.unlisted("만두")),
                        null,
                        DATE.atTime(19, 0),
                        card));
    }
}
