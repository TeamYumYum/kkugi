package com.ssafy.kkugi.domain.coaching.presentation;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ssafy.kkugi.domain.coaching.application.CoachingToday;
import com.ssafy.kkugi.domain.coaching.model.*;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.security.*;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.math.BigDecimal;
import java.time.*;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

// S15P31E101-476 T13-T15. 실제 조회 서비스와 인증 필터를 거친다.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class LastMealRecommendationControllerTest {
    private static final LocalDate DATE = LocalDate.of(2026, 11, 3);
    private static final String PATH = "/api/v1/last-meal-recommendations/";
    @Autowired MockMvc mvc;
    @Autowired JwtTokenService tokens;
    @Autowired LastMealRecommendationRepository recommendations;
    @MockitoBean MemberOnboardingStatus onboarding;
    @MockitoBean MealQueryService meals;
    @MockitoBean CoachingToday today;

    @BeforeEach
    void setup() {
        when(onboarding.isOnboarded(anyLong())).thenReturn(true);
        when(today.now()).thenReturn(DATE.atTime(19, 0).atOffset(ZoneOffset.ofHours(9)));
        when(today.get()).thenReturn(DATE);
    }

    private String token(long id) {
        return "Bearer "
                + tokens.createAccessToken(
                        new AuthenticatedMember(id, MemberRole.USER), UUID.randomUUID().toString());
    }

    private LastMealBasis basis(int kcal) {
        return new LastMealBasis(
                new BigDecimal("2000"),
                new MacroRatio(new BigDecimal("40"), new BigDecimal("30"), new BigDecimal("30")),
                kcal,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO);
    }

    private LastMealRecommendation recommended(long id) {
        return LastMealRecommendation.recommended(
                id,
                DATE,
                basis(1600),
                new LastMealItem(
                        10L,
                        "추천 음식",
                        100,
                        new BigDecimal("200"),
                        new BigDecimal("20"),
                        new BigDecimal("10"),
                        new BigDecimal("5"),
                        "영양을 채워 봐요."));
    }

    @Test
    void statuses() throws Exception {
        recommendations.saveAndFlush(recommended(2L));
        mvc.perform(get(PATH + DATE).header(HttpHeaders.AUTHORIZATION, token(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("NOT_READY"));
        recommendations.saveAndFlush(recommended(1L));
        mvc.perform(get(PATH + DATE).header(HttpHeaders.AUTHORIZATION, token(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("RECOMMENDED"))
                .andExpect(jsonPath("$.data.foods[0].foodId").value(10))
                .andExpect(jsonPath("$.data.lightDinner").value(false))
                .andExpect(jsonPath("$.data.shortfalls").isEmpty())
                .andExpect(jsonPath("$.data.insufficient").value(false))
                .andExpect(jsonPath("$.data.pages[0].insufficient").value(false))
                .andExpect(jsonPath("$.data.pages[0].foods[0].foodId").value(10))
                .andExpect(jsonPath("$.data.pages[0].lightDinner").value(false))
                .andExpect(jsonPath("$.data.pages[0].shortfalls").isEmpty())
                .andExpect(jsonPath("$.data.food.foodId").value(10))
                .andExpect(jsonPath("$.data.food.foodName").value("추천 음식"))
                .andExpect(jsonPath("$.data.food.grams").value(100))
                .andExpect(jsonPath("$.data.food.nutrition.kcal").value(200))
                .andExpect(jsonPath("$.data.food.nutrition.carbohydrateG").value(20))
                .andExpect(jsonPath("$.data.food.nutrition.proteinG").value(10))
                .andExpect(jsonPath("$.data.food.nutrition.fatG").value(5))
                .andExpect(jsonPath("$.data.food.nutritionPer100g.kcal").value(200))
                .andExpect(jsonPath("$.data.food.nutritionPer100g.carbohydrateG").value(20))
                .andExpect(jsonPath("$.data.food.nutritionPer100g.proteinG").value(10))
                .andExpect(jsonPath("$.data.food.nutritionPer100g.fatG").value(5))
                .andExpect(jsonPath("$.data.food.name").doesNotExist())
                .andExpect(jsonPath("$.data.food.kcalPer100g").doesNotExist())
                .andExpect(jsonPath("$.data.reason").value("영양을 채워 봐요."))
                .andExpect(jsonPath("$.data.basis.targetKcal").value(2000))
                .andExpect(jsonPath("$.data.basis.intakeKcal").value(1600))
                .andExpect(jsonPath("$.data.basis.deficientNutrients.length()").value(3))
                .andExpect(jsonPath("$.data.asOf").value("2026-11-03T19:00:00+09:00"));
        recommendations.saveAndFlush(LastMealRecommendation.goalMet(3L, DATE, basis(1800)));
        mvc.perform(get(PATH + DATE).header(HttpHeaders.AUTHORIZATION, token(3)))
                .andExpect(jsonPath("$.data.status").value("GOAL_MET"));
        var pending =
                recommendations.saveAndFlush(
                        LastMealRecommendation.firstAttemptFailed(
                                4L, DATE, basis(1600), DATE.atTime(17, 10)));
        mvc.perform(get(PATH + DATE).header(HttpHeaders.AUTHORIZATION, token(4)))
                .andExpect(jsonPath("$.data.status").value("UNAVAILABLE"));
        pending.abandon(DATE.atTime(17, 10));
        recommendations.flush();
        mvc.perform(get(PATH + DATE).header(HttpHeaders.AUTHORIZATION, token(4)))
                .andExpect(jsonPath("$.data.status").value("UNAVAILABLE"));
    }

    @Test
    void hiddenAfterEveningMeal() throws Exception {
        recommendations.saveAndFlush(recommended(1L));
        when(meals.hasMealEatenAtOrAfter(1L, DATE.atTime(17, 0))).thenReturn(true);
        mvc.perform(get(PATH + DATE).header(HttpHeaders.AUTHORIZATION, token(1)))
                .andExpect(jsonPath("$.data.hidden").value(true));
        when(meals.hasMealEatenAtOrAfter(1L, DATE.atTime(17, 0))).thenReturn(false);
        mvc.perform(get(PATH + DATE).header(HttpHeaders.AUTHORIZATION, token(1)))
                .andExpect(jsonPath("$.data.hidden").value(false));
    }

    @Test
    void futureDateAndAuth() throws Exception {
        mvc.perform(get(PATH + DATE.plusDays(1)).header(HttpHeaders.AUTHORIZATION, token(1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        mvc.perform(get(PATH + DATE)).andExpect(status().isUnauthorized());
    }
}
