package com.ssafy.kkugi.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.coaching.application.LastMealSuggester.*;
import com.ssafy.kkugi.domain.coaching.model.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class FakeLastMealSuggesterTest {
    @Test
    void choosesFirstServerOption() {
        assertThat(new FakeLastMealSuggester().suggest(request()))
                .isEqualTo(new Suggested("1", "local-fake"));
    }

    static Request request() {
        return new Request(
                Set.of(LastMealMacro.PROTEIN),
                HealthGoal.MAINTAIN,
                false,
                List.of(new Option("1", 300, List.of(new Food("음식", 150, null)))));
    }
}
