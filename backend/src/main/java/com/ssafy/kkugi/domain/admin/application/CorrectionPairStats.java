package com.ssafy.kkugi.domain.admin.application;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 검수 현황(REQ-ADMIN-08). 조건에 맞는 검수 대상 쌍 전체를 센 값이며, 대기·승인·반려를 더하면 쌍 수다.
 *
 * @param correctionRate 고친 쌍 수 / 쌍 수. 소수 넷째 자리까지 반올림한다. 쌍이 없으면 null
 */
public record CorrectionPairStats(
        long pendingCount,
        long approvedCount,
        long rejectedCount,
        long pairCount,
        long correctedCount,
        BigDecimal correctionRate) {

    private static final int RATE_SCALE = 4;

    static CorrectionPairStats of(
            long approvedCount, long rejectedCount, long pairCount, long correctedCount) {
        BigDecimal rate =
                pairCount == 0
                        ? null
                        : BigDecimal.valueOf(correctedCount)
                                .divide(
                                        BigDecimal.valueOf(pairCount),
                                        RATE_SCALE,
                                        RoundingMode.HALF_UP);
        return new CorrectionPairStats(
                pairCount - approvedCount - rejectedCount,
                approvedCount,
                rejectedCount,
                pairCount,
                correctedCount,
                rate);
    }
}
