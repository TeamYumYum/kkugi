package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.ActivityLevel;
import com.ssafy.kkugi.domain.coaching.model.Gender;
import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.member.application.MemberProfileQueryService;
import com.ssafy.kkugi.domain.member.application.MemberProfileSnapshot;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 목표 계산의 입력: 지금 프로필과 최신 체중. 프로필은 Member 공개 조회로 읽어 시점 값으로 보관한다(모델 문서 5장). 몸무게는 프로필의 시작 체중이 아니라
 * Coaching의 현재 몸무게를 쓴다(S15P31E101-230). 계획 서비스와 주간 재조정 스냅숏이 함께 쓴다(S15P31E101-499).
 */
@Component
@RequiredArgsConstructor
public class PlanInputSource {

    private final MemberProfileQueryService memberProfiles;
    private final LatestWeightService latestWeights;

    /** 탈퇴 등으로 프로필이 없으면 비어 있다. */
    public Optional<PlanInput> current(long memberId) {
        return memberProfiles.findProfile(memberId).map(p -> of(memberId, p));
    }

    /**
     * Member는 enum을 이름 문자열로 내보낸다. 값 이름은 ERD 2장과 같아 Coaching enum으로 그대로 바꾼다. 몸무게는 가장 최근 체중 기록이고, 기록이
     * 없으면 프로필의 시작 체중이다.
     */
    PlanInput of(long memberId, MemberProfileSnapshot profile) {
        return new PlanInput(
                Gender.valueOf(profile.gender()),
                profile.birthDate(),
                profile.heightCm(),
                latestWeights.resolve(memberId, profile.startWeightKg()).weightKg(),
                HealthGoal.valueOf(profile.healthGoal()),
                ActivityLevel.valueOf(profile.activityLevel()));
    }
}
