package com.ssafy.kkugi.domain.member.application;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 다른 컨텍스트에 내보내는 프로필(컨텍스트 맵 Member → Coaching, Member → Workout). 닉네임은 내보내지 않는다. enum은 이름 문자열이다.
 * Member의 enum은 model에 있어 다른 컨텍스트가 참조할 수 없기 때문이다(ADR-0021). 값 이름은 ERD 2장과 같다.
 *
 * @param gender {@code MALE}, {@code FEMALE}
 * @param startWeightKg 온보딩 때 입력한 시작 체중. 현재 몸무게는 Coaching 체중 기록이 갖는다(S15P31E101-237)
 * @param healthGoal {@code LOSE}, {@code MAINTAIN}, {@code GAIN}
 * @param activityLevel {@code SEDENTARY}, {@code LIGHT}, {@code MODERATE}, {@code ACTIVE}, {@code
 *     VERY_ACTIVE}
 */
public record MemberProfileSnapshot(
        String gender,
        LocalDate birthDate,
        BigDecimal heightCm,
        BigDecimal startWeightKg,
        String healthGoal,
        String activityLevel) {}
