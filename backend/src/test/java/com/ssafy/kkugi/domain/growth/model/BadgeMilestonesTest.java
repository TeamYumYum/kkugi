package com.ssafy.kkugi.domain.growth.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

class BadgeMilestonesTest {
    static Badge diet(int threshold) {
        Badge badge = new Badge();
        ReflectionTestUtils.setField(badge, "category", "DIET");
        ReflectionTestUtils.setField(badge, "conditionKind", "STREAK_DAYS");
        ReflectionTestUtils.setField(badge, "threshold", threshold);
        return badge;
    }

    // T1
    @ParameterizedTest
    @CsvSource({"2,0", "3,1", "6,1", "7,2", "29,2", "30,3", "99,3", "100,4", "101,4"})
    void eachBoundary(int longest, int count) {
        assertThat(
                        List.of(3, 7, 30, 100).stream()
                                .map(BadgeMilestonesTest::diet)
                                .filter(b -> b.qualifiesDietStreak(longest))
                                .count())
                .isEqualTo(count);
    }
}
