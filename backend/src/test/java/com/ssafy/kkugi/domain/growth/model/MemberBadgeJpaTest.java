package com.ssafy.kkugi.domain.growth.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
@Sql("/growth/badge-definitions.sql")
class MemberBadgeJpaTest {
    @Autowired BadgeRepository definitions;
    @Autowired MemberBadgeRepository awards;

    @BeforeEach
    void clearAwards() {
        awards.deleteAllInBatch();
    }

    // T14
    @Test
    void uniqueMemberAndBadge() {
        var badges =
                definitions.findAllByCategoryAndConditionKindOrderByThresholdAsc(
                        "DIET", "STREAK_DAYS");
        var now = LocalDateTime.of(2026, 10, 29, 12, 0);
        awards.saveAndFlush(
                MemberBadge.awardStreak(1L, badges.get(0), BadgeStreakKind.DIET, 7, now));
        awards.saveAndFlush(
                MemberBadge.awardStreak(2L, badges.get(0), BadgeStreakKind.DIET, 7, now));
        awards.saveAndFlush(
                MemberBadge.awardStreak(1L, badges.get(1), BadgeStreakKind.DIET, 7, now));
        assertThat(awards.count()).isEqualTo(3);
        assertThatThrownBy(
                        () ->
                                awards.saveAndFlush(
                                        MemberBadge.awardStreak(
                                                1L, badges.get(0), BadgeStreakKind.DIET, 7, now)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
