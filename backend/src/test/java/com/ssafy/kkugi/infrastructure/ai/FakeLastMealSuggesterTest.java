package com.ssafy.kkugi.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.coaching.application.LastMealSuggester.*;
import com.ssafy.kkugi.domain.coaching.model.*;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;

class FakeLastMealSuggesterTest {
    @Test
    void choosesFirstCandidateWithServingOr100g() {
        FakeLastMealSuggester fake = new FakeLastMealSuggester();
        Candidate first = candidate(1, 150);
        Candidate second = candidate(2, 200);
        var result = (Suggested) fake.suggest(request(List.of(first, second)));
        assertThat(result.foodId()).isEqualTo(1);
        assertThat(result.grams()).isEqualTo(150);
        var noServing = (Suggested) fake.suggest(request(List.of(candidate(1, null), second)));
        assertThat(noServing.foodId()).isEqualTo(1);
        assertThat(noServing.grams()).isEqualTo(100);
    }

    static Candidate candidate(long id, Integer serving) {
        return new Candidate(
                id,
                "음식",
                new BigDecimal("200"),
                new BigDecimal("20"),
                new BigDecimal("10"),
                new BigDecimal("5"),
                serving);
    }

    static Request request(List<Candidate> candidates) {
        return new Request(
                Set.of(LastMealMacro.PROTEIN),
                new LastMealBasis.KcalRange(new BigDecimal("200.1"), new BigDecimal("600.9")),
                HealthGoal.MAINTAIN,
                candidates);
    }
}
