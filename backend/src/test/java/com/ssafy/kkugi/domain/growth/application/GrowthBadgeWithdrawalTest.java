package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import com.ssafy.kkugi.domain.growth.model.BadgeRepository;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

class GrowthBadgeWithdrawalTest extends GrowthIntegrationTestSupport {
    @MockitoBean MemberOnboardingStatus memberStatus;
    @Autowired BadgeRepository definitions;

    // T12
    @Test
    void eraseAndLateResults() {
        startWithDiet(1L, 1, 2, 3);
        assertThat(memberBadgeRepository.findAllByMemberIdOrderByIdAsc(1L)).hasSize(1);
        given(memberStatus.isWithdrawn(1L)).willReturn(true);
        service.erase(1L);
        service.erase(1L);
        service.applyDailyResult(1L, d(10, 4), true);
        service.start(1L, d(10, 29));
        assertThat(memberBadgeRepository.findAllByMemberIdOrderByIdAsc(1L)).isEmpty();
        assertThat(growthRecordRepository.findByMemberId(1L)).isEmpty();
        assertThat(dailyJudgmentRepository.findAllByMemberIdOrderByGoalDateAsc(1L)).isEmpty();
        assertThat(memberLockRepository.existsByMemberId(1L)).isFalse();
        assertThat(
                        definitions.findAllByCategoryAndConditionKindOrderByThresholdAsc(
                                "DIET", "STREAK_DAYS"))
                .hasSize(4);
    }
}
