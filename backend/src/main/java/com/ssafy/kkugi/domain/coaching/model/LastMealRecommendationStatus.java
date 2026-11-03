package com.ssafy.kkugi.domain.coaching.model;

/** 마지막 끼니 추천의 저장 상태(REQ-COACH-08, S15P31E101-474). */
public enum LastMealRecommendationStatus {
    RECOMMENDED,
    GOAL_MET,
    RETRY_PENDING,
    UNAVAILABLE
}
