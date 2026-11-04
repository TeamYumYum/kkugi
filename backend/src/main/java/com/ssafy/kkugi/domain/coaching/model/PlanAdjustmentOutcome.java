package com.ssafy.kkugi.domain.coaching.model;

/** 주간 재조정 한 번의 결과(구현 기준 4.2). 실패는 기록하지 않으므로 값이 없다. 다음 실행 때 다시 시도하기 때문이다. */
public enum PlanAdjustmentOutcome {
    /** 새 목표로 새 버전을 열었다. */
    ADJUSTED,
    /** 기록 부족이나 기록 이상으로 목표를 그대로 두었다. */
    HELD,
    /** 읽은 뒤 계획이 바뀌어 결과를 버렸다. */
    DISCARDED,
    /** 회원이 직접 고친 계획이라 목표는 두고 추천값만 남겼다. */
    MANUAL_KEPT
}
