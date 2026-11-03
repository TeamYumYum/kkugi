package com.ssafy.kkugi.domain.growth.model;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class MemberBadgeTest {
    // T2
    @Test
    void validEvidence() {
        Badge badge = BadgeMilestonesTest.diet(3);
        LocalDateTime now = LocalDateTime.of(2026, 10, 29, 12, 0);
        for (int evidence : new int[] {-1, 0, 2}) {
            assertThatThrownBy(
                            () ->
                                    MemberBadge.awardStreak(
                                            1L, badge, BadgeStreakKind.DIET, evidence, now))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        ReflectionTestUtils.setField(badge, "category", "WORKOUT");
        assertThatThrownBy(() -> MemberBadge.awardStreak(1L, badge, BadgeStreakKind.DIET, 7, now))
                .isInstanceOf(IllegalArgumentException.class);
        ReflectionTestUtils.setField(badge, "category", "DIET");
        ReflectionTestUtils.setField(badge, "conditionKind", "FIRST_RECORD");
        assertThatThrownBy(() -> MemberBadge.awardStreak(1L, badge, BadgeStreakKind.DIET, 7, now))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
