package com.ssafy.kkugi.domain.growth.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

class BadgeMilestonesTest {
    static Badge definition(BadgeStreakKind kind, int threshold) {
        Badge badge = new Badge();
        ReflectionTestUtils.setField(badge, "category", kind.getCategory());
        ReflectionTestUtils.setField(badge, "conditionKind", kind.getConditionKind());
        ReflectionTestUtils.setField(badge, "threshold", threshold);
        return badge;
    }

    static Badge diet(int threshold) {
        return definition(BadgeStreakKind.DIET, threshold);
    }

    /** 그 묶음의 문턱 전부를 만들어, 최장 스트릭으로 받을 수 있는 단계가 몇 개인지 센다. */
    private static long qualifying(BadgeStreakKind kind, int longest) {
        return kind.getThresholds().stream()
                .map(threshold -> definition(kind, threshold))
                .filter(badge -> badge.qualifiesStreak(kind, longest))
                .count();
    }

    // T1 (S15P31E101-298)
    @ParameterizedTest
    @CsvSource({"2,0", "3,1", "6,1", "7,2", "29,2", "30,3", "99,3", "100,4", "101,4"})
    void eachBoundary(int longest, int count) {
        assertThat(qualifying(BadgeStreakKind.DIET, longest)).isEqualTo(count);
    }

    // T1 (S15P31E101-451)
    @ParameterizedTest
    @CsvSource({"0,0", "1,1", "3,1", "4,2", "11,2", "12,3", "25,3", "26,4", "27,4"})
    void workoutThresholds(int longest, int count) {
        assertThat(qualifying(BadgeStreakKind.WORKOUT, longest)).isEqualTo(count);
    }
}
