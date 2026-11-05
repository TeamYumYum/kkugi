package com.ssafy.kkugi.domain.coaching.application;

/** 회원 한 명의 주간 재조정 결과. 배치가 결과별 수를 세어 로그에 남긴다. 저장되는 결과는 {@code PlanAdjustmentOutcome}이다. */
public enum WeeklyAdjustResult {
    ADJUSTED,
    HELD,
    MANUAL_KEPT,
    DISCARDED,
    /** 계산 서버가 실패했다. 기록하지 않으므로 다음 실행 때 다시 시도한다. */
    FAILED,
    /** 이번 주에 이미 처리했거나, 열린 계획·프로필이 없다. */
    SKIPPED
}
