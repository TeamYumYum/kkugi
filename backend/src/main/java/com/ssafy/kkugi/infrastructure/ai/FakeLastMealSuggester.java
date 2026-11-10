package com.ssafy.kkugi.infrastructure.ai;

import com.ssafy.kkugi.domain.coaching.application.LastMealSuggester;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** 로컬에서는 서버의 첫 조합을 고른다(S15P31E101-583). */
@Component
@ConditionalOnProperty(name = "kkugi.ai.last-meal.fake.enabled", havingValue = "true")
public class FakeLastMealSuggester implements LastMealSuggester {
    @Override
    public Result suggest(Request request) {
        if (request.options().isEmpty()) return new Failed(Failure.UNAVAILABLE);
        return new Suggested(request.options().getFirst().optionId(), "local-fake");
    }
}
