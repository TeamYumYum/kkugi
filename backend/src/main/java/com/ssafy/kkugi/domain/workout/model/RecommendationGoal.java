package com.ssafy.kkugi.domain.workout.model;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 추천 루틴의 건강 목표 규칙(D52, S15P31E101-488). Member의 건강 목표를 직접 쓰지 않고 호출하는 쪽이 Member 공개 조회의 값을
 * 옮긴다(ADR-0008, S15P31E101-489). 목표가 없으면 유지 규칙을 쓴다. 횟수는 목표와 관계없이 기본 운동 10회, 보조 운동 12회이고 목표는 세트 수와
 * 유산소 시간만 정한다.
 */
@Getter
@RequiredArgsConstructor
public enum RecommendationGoal {
    LOSE(3, 2, 25),
    MAINTAIN(3, 2, 15),
    GAIN(4, 3, 10);

    public static final int BASE_REPS = 10;
    public static final int ACCESSORY_REPS = 12;

    private final int baseSets;
    private final int accessorySets;
    private final int cardioMinutes;
}
