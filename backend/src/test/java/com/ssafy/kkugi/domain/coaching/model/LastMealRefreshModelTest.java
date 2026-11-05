package com.ssafy.kkugi.domain.coaching.model;

import static org.assertj.core.api.Assertions.*;

import com.ssafy.kkugi.global.error.*;
import java.math.BigDecimal;
import java.time.*;
import org.junit.jupiter.api.Test;

class LastMealRefreshModelTest {
    static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 4, 18, 0);
    static final Duration TIMEOUT = Duration.ofMinutes(2);

    LastMealBasis basis() {
        return new LastMealBasis(
                new BigDecimal("2000"),
                new MacroRatio(new BigDecimal("40"), new BigDecimal("30"), new BigDecimal("30")),
                1600,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO);
    }

    LastMealRecommendation recommendation() {
        return LastMealRecommendation.firstAttemptFailed(
                1L, NOW.toLocalDate(), basis(), NOW.plusMinutes(10));
    }

    @Test
    void twoCompletionsThenThirdRejected() {
        var r = recommendation();
        for (int i = 0; i < 2; i++) {
            var at = NOW.plusMinutes(i);
            r.requestRefresh(at, 2, TIMEOUT);
            assertThat(r.finishRefresh(at, LastMealRefreshResult.SUGGESTED, at, TIMEOUT)).isTrue();
        }
        assertThat(r.getRefreshCount()).isEqualTo(2);
        assertThatThrownBy(() -> r.requestRefresh(NOW.plusMinutes(2), 2, TIMEOUT))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e ->
                                assertThat(e.getErrorCode())
                                        .isEqualTo(ErrorCode.LAST_MEAL_REFRESH_UNAVAILABLE));
    }

    @Test
    void eachNonAiResultConsumesButAiFailureDoesNot() {
        for (var result : LastMealRefreshResult.values()) {
            var r = recommendation();
            r.requestRefresh(NOW, 2, TIMEOUT);
            r.finishRefresh(NOW, result, NOW, TIMEOUT);
            assertThat(r.getRefreshCount())
                    .isEqualTo(result == LastMealRefreshResult.AI_FAILED ? 0 : 1);
            assertThat(r.getItem()).isNull();
            assertThat(r.getRefreshRequestedAt()).isNull();
            assertThat(r.getLastRefreshResult()).isEqualTo(result);
        }
    }

    @Test
    void expiredSameRequestDiscardsResultAndClearsProgress() {
        var r = recommendation();
        r.requestRefresh(NOW, 2, TIMEOUT);
        assertThat(
                        r.finishRefresh(
                                NOW, LastMealRefreshResult.SUGGESTED, NOW.plusMinutes(3), TIMEOUT))
                .isFalse();
        assertThat(r.getRefreshCount()).isZero();
        assertThat(r.getRefreshRequestedAt()).isNull();
        assertThat(r.getLastRefreshResult()).isEqualTo(LastMealRefreshResult.AI_FAILED);
        assertThat(r.getStatus()).isEqualTo(LastMealRecommendationStatus.RETRY_PENDING);
    }

    @Test
    void timeoutBoundaryAndOldResult() {
        var r = recommendation();
        r.requestRefresh(NOW, 2, TIMEOUT);
        assertThat(r.refreshing(NOW.plus(TIMEOUT), TIMEOUT)).isTrue();
        assertThat(r.refreshing(NOW.plus(TIMEOUT).plusNanos(1000), TIMEOUT)).isFalse();
        r.requestRefresh(NOW.plusMinutes(3), 2, TIMEOUT);
        assertThat(
                        r.finishRefresh(
                                NOW, LastMealRefreshResult.SUGGESTED, NOW.plusMinutes(3), TIMEOUT))
                .isFalse();
        assertThat(r.getRefreshCount()).isZero();
    }
}
