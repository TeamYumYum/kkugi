package com.ssafy.kkugi.domain.workout.model;

/** 중량의 의미. 추가 중량에는 체중을 합산하지 않으며 보조 중량은 양수다(D25·D26). */
public enum ExerciseWeightType {
    EXTERNAL,
    ADDITIONAL,
    ASSISTANCE,
    NONE
}
