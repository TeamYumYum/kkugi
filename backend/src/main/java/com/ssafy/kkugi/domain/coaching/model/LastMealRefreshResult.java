package com.ssafy.kkugi.domain.coaching.model;

/** 마지막 끼니 다시 추천의 처리 결과(S15P31E101-513). */
public enum LastMealRefreshResult {
    /** 새 음식 장을 저장했다. */
    SUGGESTED,
    /** 처리 시점에 목표 열량의 90% 이상을 섭취했다. */
    GOAL_MET,
    /** 처리 시점의 남은 열량이 추천 상한을 넘었다. */
    OVER_LIMIT,
    /** 오늘 본 음식을 제외하면 후보가 없다. */
    NO_CANDIDATE,
    /** 추천 계산이나 AI 호출이 실패했거나 요청이 만료됐다. */
    AI_FAILED
}
