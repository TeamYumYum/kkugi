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

/**
 * 프로필 수정의 입력(REQ-MEMBER-08). 몸무게는 받지 않는다. 프로필의 몸무게는 온보딩 때 입력한 시작 체중이고, 현재 몸무게는 Coaching 체중 기록이
 * 갖는다(S15P31E101-237). 값의 규칙은 값 객체가 확인한다.
 */
public record ProfileUpdateCommand(
        String nickname,
        HealthGoal healthGoal,
        Gender gender,
        LocalDate birthDate,
        BigDecimal heightCm,
        ActivityLevel activityLevel) {

    Nickname toNickname() {
        return Nickname.of(nickname);
    }

    /**
     * @param today 생년월일 판정의 기준일(한국 시간 오늘)
     * @param startWeight 저장된 시작 체중. 수정해도 그대로 둔다
     */
    BodyInfo toBodyInfo(LocalDate today, MemberWeightKg startWeight) {
        return BodyInfo.of(
                gender,
                BirthDate.of(birthDate, today),
                HeightCm.of(heightCm),
                startWeight,
                activityLevel);
    }
}
