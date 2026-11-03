package com.ssafy.kkugi.infrastructure.ai;

import com.ssafy.kkugi.domain.coaching.application.LastMealSuggester;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** 로컬에서는 첫 후보와 제공량을 사용한다. 제공량이 없으면 100g이다(S15P31E101-476 D6). */
@Component
@ConditionalOnProperty(name = "kkugi.ai.last-meal.fake.enabled", havingValue = "true")
public class FakeLastMealSuggester implements LastMealSuggester {
    @Override
    public Result suggest(Request request) {
        if (request.candidates().isEmpty()) return new Failed(Failure.UNAVAILABLE);
        Candidate food = request.candidates().getFirst();
        return new Suggested(
                food.foodId(),
                food.servingGrams() == null ? 100 : food.servingGrams(),
                "부족한 영양을 채우는 데 도움이 돼요.",
                "local-fake");
    }
}
