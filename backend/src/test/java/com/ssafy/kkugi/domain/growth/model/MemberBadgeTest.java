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
            assertThatThrownBy(() -> MemberBadge.awardDiet(1L, badge, evidence, now))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        ReflectionTestUtils.setField(badge, "category", "WORKOUT");
        assertThatThrownBy(() -> MemberBadge.awardDiet(1L, badge, 7, now))
                .isInstanceOf(IllegalArgumentException.class);
        ReflectionTestUtils.setField(badge, "category", "DIET");
        ReflectionTestUtils.setField(badge, "conditionKind", "FIRST_RECORD");
        assertThatThrownBy(() -> MemberBadge.awardDiet(1L, badge, 7, now))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
