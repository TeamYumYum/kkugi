package com.ssafy.kkugi.domain.member.application;

import com.ssafy.kkugi.domain.member.model.ActivityLevel;
import com.ssafy.kkugi.domain.member.model.Gender;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import java.math.BigDecimal;
import java.time.LocalDate;

/** 온보딩 입력(REQ-MEMBER-05, Q-MEMBER-04). 값의 규칙은 값 객체가 확인한다. */
public record OnboardingCommand(
        String nickname,
        HealthGoal healthGoal,
        Gender gender,
        LocalDate birthDate,
        BigDecimal heightCm,
        BigDecimal weightKg,
        ActivityLevel activityLevel) {}
