package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.LastMealBasis;
import com.ssafy.kkugi.domain.coaching.model.LastMealItem;
import java.time.OffsetDateTime;

/** 조회 시 계산한 숨김 여부와 저장된 판단 근거(S15P31E101-476 D8). */
public record LastMealView(
        Status status,
        boolean hidden,
        LastMealItem item,
        LastMealBasis basis,
        OffsetDateTime asOf,
        java.util.List<Page> pages,
        int refreshRemaining,
        boolean refreshing,
        com.ssafy.kkugi.domain.coaching.model.LastMealRefreshResult lastRefreshResult,
        com.ssafy.kkugi.domain.coaching.model.LastMealRefreshBlockedReason refreshBlockedReason,
        com.ssafy.kkugi.domain.coaching.model.LastMealCombo combo) {
    public LastMealView(
            Status status,
            boolean hidden,
            LastMealItem item,
            LastMealBasis basis,
            OffsetDateTime asOf,
            java.util.List<Page> pages,
            int refreshRemaining,
            boolean refreshing,
            com.ssafy.kkugi.domain.coaching.model.LastMealRefreshResult lastRefreshResult,
            com.ssafy.kkugi.domain.coaching.model.LastMealRefreshBlockedReason blockedReason) {
        this(
                status,
                hidden,
                item,
                basis,
                asOf,
                pages,
                refreshRemaining,
                refreshing,
                lastRefreshResult,
                blockedReason,
                item == null
                        ? null
                        : new com.ssafy.kkugi.domain.coaching.model.LastMealCombo(
                                java.util.List.of(item), false, java.util.Map.of()));
    }

    public record Page(
            LastMealItem item,
            LastMealBasis basis,
            java.time.LocalDateTime createdAt,
            com.ssafy.kkugi.domain.coaching.model.LastMealCombo combo) {
        public Page(LastMealItem item, LastMealBasis basis, java.time.LocalDateTime createdAt) {
            this(
                    item,
                    basis,
                    createdAt,
                    new com.ssafy.kkugi.domain.coaching.model.LastMealCombo(
                            java.util.List.of(item), false, java.util.Map.of()));
        }
    }

    public enum Status {
        NOT_READY,
        RECOMMENDED,
        GOAL_MET,
        UNAVAILABLE
    }
}
