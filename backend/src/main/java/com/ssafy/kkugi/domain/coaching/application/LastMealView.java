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
        OffsetDateTime asOf) {
    public enum Status {
        NOT_READY,
        RECOMMENDED,
        GOAL_MET,
        UNAVAILABLE
    }
}
