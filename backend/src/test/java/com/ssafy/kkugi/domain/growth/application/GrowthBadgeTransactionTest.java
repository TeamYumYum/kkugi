package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

import com.ssafy.kkugi.domain.growth.model.MemberBadge;
import com.ssafy.kkugi.domain.growth.model.MemberBadgeRepository;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

class GrowthBadgeTransactionTest extends GrowthIntegrationTestSupport {
    @MockitoSpyBean MemberBadgeRepository awards;

    RuntimeException failure(boolean integrity) {
        return integrity
                ? new DataIntegrityViolationException("badge write failed")
                : new IllegalStateException("badge write failed");
    }

    // T9: rollback and retry on a fresh attempt, including integrity failures.
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void failedBadgeRollsBackDaily(boolean integrity) {
        startWithDiet(1L, 1, 2);
        doThrow(failure(integrity)).when(awards).saveAndFlush(any(MemberBadge.class));
        assertThatThrownBy(() -> service.applyDailyResult(1L, d(10, 3), true))
                .isInstanceOf(RuntimeException.class);
        assertThat(dietDays(1L)).isEqualTo(2);
        assertThat(dailyJudgmentRepository.existsByMemberIdAndGoalDate(1L, d(10, 3))).isFalse();
        assertThat(awards.findAllByMemberIdOrderByIdAsc(1L)).isEmpty();
        reset(awards);
        service.applyDailyResult(1L, d(10, 3), true);
        assertThat(awards.findAllByMemberIdOrderByIdAsc(1L)).hasSize(1);
    }

    // T10: failure after the first milestone insert still rolls back both awards.
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void failedStartRollsBack(boolean integrity) {
        for (int i = 1; i <= 7; i++) service.applyDailyResult(1L, d(10, i), true);
        var attempts = new AtomicInteger();
        doAnswer(
                        inv -> {
                            if (attempts.incrementAndGet() == 2) throw failure(integrity);
                            return callReal(awards, inv);
                        })
                .when(awards)
                .saveAndFlush(any(MemberBadge.class));
        assertThatThrownBy(() -> service.start(1L, d(10, 29))).isInstanceOf(RuntimeException.class);
        assertThat(growthRecordRepository.findByMemberId(1L)).isEmpty();
        assertThat(awards.findAllByMemberIdOrderByIdAsc(1L)).isEmpty();
        assertThat(dailyJudgmentRepository.findAllByMemberIdOrderByGoalDateAsc(1L)).hasSize(7);
        reset(awards);
        service.start(1L, d(10, 29));
        assertThat(awards.findAllByMemberIdOrderByIdAsc(1L)).hasSize(2);
    }
}
