package com.ssafy.kkugi.domain.member.application;

import com.ssafy.kkugi.domain.member.event.MemberOnboarded;
import com.ssafy.kkugi.domain.member.model.BirthDate;
import com.ssafy.kkugi.domain.member.model.BodyInfo;
import com.ssafy.kkugi.domain.member.model.HeightCm;
import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.domain.member.model.MemberWeightKg;
import com.ssafy.kkugi.domain.member.model.Nickname;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 온보딩 유스케이스(REQ-MEMBER-05·06). 회원을 쓰기 잠금으로 읽으므로 같은 회원의 온보딩이 겹치면 뒤쪽은 앞쪽의 커밋을 기다린 뒤 {@code
 * MEMBER_ALREADY_ONBOARDED}로 거절된다. 이벤트는 이 트랜잭션이 커밋된 뒤에만 구독자에게 전달된다(ADR-0008).
 */
@Service
@RequiredArgsConstructor
public class MemberOnboardingService {

    private final MemberRepository memberRepository;
    private final MemberClock clock;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public Member completeOnboarding(Long memberId, OnboardingCommand command) {
        Member member =
                memberRepository
                        .findByIdForUpdate(memberId)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.NOT_FOUND, "회원을 찾을 수 없다"));
        BodyInfo bodyInfo =
                BodyInfo.of(
                        command.gender(),
                        BirthDate.of(command.birthDate(), clock.today()),
                        HeightCm.of(command.heightCm()),
                        MemberWeightKg.of(command.weightKg()),
                        command.activityLevel());
        member.completeOnboarding(
                Nickname.of(command.nickname()), bodyInfo, command.healthGoal(), clock.now());
        eventPublisher.publishEvent(new MemberOnboarded(member.getId()));
        return member;
    }
}
