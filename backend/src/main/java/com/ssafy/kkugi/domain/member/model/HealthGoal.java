package com.ssafy.kkugi.domain.member.model;

/** 건강 목표({@code member_profile.health_goal}, ERD 2장). 값 이름은 Coaching과 같지만 공유하지 않는다(ADR-0021). */
public enum HealthGoal {
    LOSE,
    MAINTAIN,
    GAIN
}
