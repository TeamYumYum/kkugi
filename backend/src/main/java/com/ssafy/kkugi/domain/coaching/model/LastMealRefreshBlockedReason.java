package com.ssafy.kkugi.domain.coaching.model;

/** 지금 마지막 끼니를 다시 추천받을 수 없는 이유(S15P31E101-513). */
public enum LastMealRefreshBlockedReason {
    /** 오늘 날짜가 아니다. */
    NOT_TODAY,
    /** 하루 다시 추천 횟수를 모두 썼다. */
    NO_REMAINING,
    /** 현재 목표 열량의 90% 이상을 섭취했다. */
    GOAL_MET,
    /** 현재 남은 열량이 추천 상한을 넘었다. */
    OVER_LIMIT
}
