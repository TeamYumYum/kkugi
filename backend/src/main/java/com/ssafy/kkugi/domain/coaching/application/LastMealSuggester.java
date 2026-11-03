package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.domain.coaching.model.LastMealBasis.KcalRange;
import com.ssafy.kkugi.domain.coaching.model.LastMealMacro;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

/** 음식 선택 포트. 외부 실패는 예외 대신 실패 결과로 반환한다(S15P31E101-476 D6). */
public interface LastMealSuggester {
    Result suggest(Request request);

    record Request(
            Set<LastMealMacro> deficientNutrients,
            KcalRange kcalRange,
            HealthGoal healthGoal,
            List<Candidate> candidates) {}

    record Candidate(
            long foodId,
            String name,
            BigDecimal kcalPer100g,
            BigDecimal carbohydrateGPer100g,
            BigDecimal proteinGPer100g,
            BigDecimal fatGPer100g,
            Integer servingGrams) {}

    sealed interface Result permits Suggested, Failed {}

    record Suggested(long foodId, int grams, String reason, String model) implements Result {}

    record Failed(Failure kind) implements Result {}

    enum Failure {
        UNAVAILABLE,
        INVALID_RESPONSE
    }
}
