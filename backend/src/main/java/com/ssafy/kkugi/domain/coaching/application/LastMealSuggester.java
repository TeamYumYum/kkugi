package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.domain.coaching.model.LastMealMacro;
import java.util.List;
import java.util.Set;

/** 서버가 확정한 조합 중 선택지 ID만 고른다(S15P31E101-583). */
public interface LastMealSuggester {
    Result suggest(Request request);

    record Request(
            Set<LastMealMacro> deficientNutrients,
            HealthGoal healthGoal,
            boolean lightDinner,
            List<Option> options) {}

    record Option(String optionId, int kcal, List<Food> foods) {}

    record Food(String name, int grams, Integer count) {}

    sealed interface Result permits Suggested, Failed {}

    record Suggested(String optionId, String model) implements Result {}

    record Failed(Failure kind) implements Result {}

    enum Failure {
        UNAVAILABLE,
        INVALID_RESPONSE
    }
}
