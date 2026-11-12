package com.ssafy.kkugi.domain.growth.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class MemberBadgeTest {
    @Test
    void 누적_조건은_정해진_분류와_양수_임계값만_허용한다() {
        LocalDateTime now = LocalDateTime.of(2026, 11, 11, 12, 0);
        Badge badge = BadgeMilestonesTest.diet(500);
        ReflectionTestUtils.setField(badge, "conditionKind", "PROTEIN_G");
        assertThat(MemberBadge.award(1L, badge, now).getEvidenceStreakCount()).isZero();
        ReflectionTestUtils.setField(badge, "category", "WORKOUT");
        assertThatThrownBy(() -> MemberBadge.award(1L, badge, now))
                .isInstanceOf(IllegalArgumentException.class);
        ReflectionTestUtils.setField(badge, "conditionKind", "VOLUME_KG");
        assertThat(MemberBadge.award(1L, badge, now).getEvidenceStreakCount()).isZero();
        ReflectionTestUtils.setField(badge, "category", "DIET");
        assertThatThrownBy(() -> MemberBadge.award(1L, badge, now))
                .isInstanceOf(IllegalArgumentException.class);
        ReflectionTestUtils.setField(badge, "category", "WORKOUT");
        ReflectionTestUtils.setField(badge, "threshold", 0);
        assertThatThrownBy(() -> MemberBadge.award(1L, badge, now))
                .isInstanceOf(IllegalArgumentException.class);
    }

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
