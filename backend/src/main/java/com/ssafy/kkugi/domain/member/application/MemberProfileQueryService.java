package com.ssafy.kkugi.domain.member.application;

import com.ssafy.kkugi.domain.member.model.BodyInfo;
import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberProfile;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 프로필 공개 조회(ADR-0008). Coaching이 코칭 계획을 만들 때, Workout이 루틴 추천의 건강 목표를 읽을 때 부른다. */
@Service
@RequiredArgsConstructor
public class MemberProfileQueryService {

    private final MemberRepository memberRepository;

    /** 온보딩 전이거나 없는 회원이면 비어 있다. */
    @Transactional(readOnly = true)
    public Optional<MemberProfileSnapshot> findProfile(Long memberId) {
        return memberRepository
                .findById(memberId)
                .filter(Member::isOnboarded)
                .map(Member::getProfile)
                .map(MemberProfileQueryService::toSnapshot);
    }

    private static MemberProfileSnapshot toSnapshot(MemberProfile profile) {
        BodyInfo body = profile.getBodyInfo();
        return new MemberProfileSnapshot(
                body.getGender().name(),
                body.getBirthDate().getValue(),
                body.getHeight().getValue(),
                body.getWeight().getValue(),
                profile.getHealthGoal().name(),
                body.getActivityLevel().name());
    }
}
