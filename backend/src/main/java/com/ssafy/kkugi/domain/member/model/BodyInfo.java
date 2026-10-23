package com.ssafy.kkugi.domain.member.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Embedded;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 신체 정보: 성별, 생년월일, 키, 몸무게, 활동량(모델 문서 1.2). 온보딩과 프로필 수정에서 함께 다니고, 프로필 변경을 알릴지 판단할 때 한 번에
 * 비교한다(Q-MEMBER-08). 다섯 값이 모두 있어야 만들어진다(Q-MEMBER-04).
 */
@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BodyInfo {

    @Enumerated(EnumType.STRING)
    @Column(name = "gender", nullable = false, length = 30)
    private Gender gender;

    @Embedded private BirthDate birthDate;

    @Embedded private HeightCm height;

    @Embedded private MemberWeightKg weight;

    @Enumerated(EnumType.STRING)
    @Column(name = "activity_level", nullable = false, length = 30)
    private ActivityLevel activityLevel;

    private BodyInfo(
            Gender gender,
            BirthDate birthDate,
            HeightCm height,
            MemberWeightKg weight,
            ActivityLevel activityLevel) {
        this.gender = gender;
        this.birthDate = birthDate;
        this.height = height;
        this.weight = weight;
        this.activityLevel = activityLevel;
    }

    /** 빠진 값이 있으면 {@link ErrorCode#INVALID_INPUT}. 각 값의 범위는 그 값 객체가 이미 확인했다. */
    public static BodyInfo of(
            Gender gender,
            BirthDate birthDate,
            HeightCm height,
            MemberWeightKg weight,
            ActivityLevel activityLevel) {
        if (gender == null
                || birthDate == null
                || height == null
                || weight == null
                || activityLevel == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "신체 정보 다섯 항목이 모두 필요하다");
        }
        return new BodyInfo(gender, birthDate, height, weight, activityLevel);
    }

    /** 몸무게만 바꾼 사본. 체중 기록으로 몸무게를 맞출 때 쓴다(S15P31E101-230). */
    BodyInfo withWeight(MemberWeightKg weight) {
        return of(gender, birthDate, height, weight, activityLevel);
    }
}
