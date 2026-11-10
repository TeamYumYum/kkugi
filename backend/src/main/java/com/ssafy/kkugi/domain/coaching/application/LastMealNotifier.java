package com.ssafy.kkugi.domain.coaching.application;

import java.time.LocalDate;

/** 저장 트랜잭션에서 호출하는 마지막 끼니 알림 포트(S15P31E101-476 D7). */
public interface LastMealNotifier {
    void notifyRecommendation(Long memberId, LocalDate date, String foodName);

    default void notifyRecommendation(
            Long memberId, LocalDate date, String foodName, boolean lightDinner) {
        notifyRecommendation(memberId, date, foodName);
    }
}
