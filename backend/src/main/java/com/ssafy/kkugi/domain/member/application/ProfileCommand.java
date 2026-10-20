package com.ssafy.kkugi.domain.member.application;

import com.ssafy.kkugi.domain.member.model.ActivityLevel;
import com.ssafy.kkugi.domain.member.model.BirthDate;
import com.ssafy.kkugi.domain.member.model.BodyInfo;
import com.ssafy.kkugi.domain.member.model.Gender;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import com.ssafy.kkugi.domain.member.model.HeightCm;
import com.ssafy.kkugi.domain.member.model.MemberWeightKg;
import com.ssafy.kkugi.domain.member.model.Nickname;
import java.math.BigDecimal;
import java.time.LocalDate;

/** 온보딩과 프로필 수정의 입력(REQ-MEMBER-05·08, Q-MEMBER-04). 값의 규칙은 값 객체가 확인한다. */
public record ProfileCommand(
        String nickname,
        HealthGoal healthGoal,
        Gender gender,
        LocalDate birthDate,
        BigDecimal heightCm,
        BigDecimal weightKg,
        ActivityLevel activityLevel) {

    Nickname toNickname() {
        return Nickname.of(nickname);
    }

    /**
     * @param today 생년월일 판정의 기준일(한국 시간 오늘)
     */
    BodyInfo toBodyInfo(LocalDate today) {
        return BodyInfo.of(
                gender,
                BirthDate.of(birthDate, today),
                HeightCm.of(heightCm),
                MemberWeightKg.of(weightKg),
                activityLevel);
    }
}
