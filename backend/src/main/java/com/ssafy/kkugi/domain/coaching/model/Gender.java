package com.ssafy.kkugi.domain.coaching.model;

/** 기초대사량 계산에 쓰는 성별. 값 이름은 ERD {@code member_profile.gender}와 같다(Q-MEMBER-04). */
public enum Gender {
    MALE(5, 1500),
    FEMALE(-161, 1200);

    /** Mifflin-St Jeor 성별 상수. */
    final int bmrConstant;

    /** 극단적 저칼로리를 막는 목표 칼로리 하한(kcal). */
    final int minTargetKcal;

    Gender(int bmrConstant, int minTargetKcal) {
        this.bmrConstant = bmrConstant;
        this.minTargetKcal = minTargetKcal;
    }
}
