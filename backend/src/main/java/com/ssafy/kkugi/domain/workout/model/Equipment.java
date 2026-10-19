package com.ssafy.kkugi.domain.workout.model;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 운동 장비. 제공 대상이 헬스장 장비 운동이므로 이 7개만 둔다(Q-WORKOUT-03, docs/design/models/workout.md 1.2). */
@Getter
@RequiredArgsConstructor
public enum Equipment {
    BARBELL("바벨"),
    DUMBBELL("덤벨"),
    CABLE("케이블"),
    MACHINE("머신"),
    SMITH_MACHINE("스미스머신"),
    PLATE("원판"),
    BODYWEIGHT("맨몸");

    private final String koreanName;
}
