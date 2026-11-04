package com.ssafy.kkugi.domain.coaching.model;

/** 코칭 계획을 만든 방법(모델 문서 1.2 계획 출처). 회원에게 보이지 않는다(Q-COACH-02). */
public enum PlanSource {
    /** 기본 공식으로 만든 첫 목표(REQ-COACH-01·02). */
    FORMULA,
    /** 주간 재조정이나 다시 계산으로 만든 목표(REQ-COACH-14·17). */
    WEEKLY,
    /** 회원이 직접 고친 목표. 주간 재조정이 덮지 않는다(REQ-COACH-14). */
    MANUAL
}
