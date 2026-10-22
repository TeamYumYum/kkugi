package com.ssafy.kkugi.domain.meal.model;

/** 사진 인식의 결과. 만들 때 정해지고 바뀌지 않는다(docs/design/models/meal.md 2.2). */
public enum RecognitionStatus {
    /** 인식 후보가 1개 이상 3개 이하다. */
    RECOGNIZED,
    /** 인식하지 못했다. 회원은 음식을 검색해 기록하고, 사진은 그 식사에 남는다(REQ-MEAL-02, Q-MEAL-18). */
    FAILED
}
