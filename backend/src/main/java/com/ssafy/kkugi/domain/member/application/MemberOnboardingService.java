package com.ssafy.kkugi.domain.member.application;

import com.ssafy.kkugi.domain.member.event.MemberOnboarded;
import com.ssafy.kkugi.domain.member.model.BodyInfo;
import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.event.DurableEventPublisher;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 온보딩 유스케이스(REQ-MEMBER-05·06). 회원을 쓰기 잠금으로 읽으므로 같은 회원의 온보딩이 겹치면 뒤쪽은 앞쪽의 커밋을 기다린 뒤 {@code
 * MEMBER_ALREADY_ONBOARDED}로 거절된다. 이벤트는 이 트랜잭션이 커밋된 뒤에만 구독자에게 전달된다(ADR-0008).
 *
 * <p>이벤트의 발행 기록을 이 트랜잭션에 함께 쓴다(ADR-0035). 커밋 직후 서버가 꺼져도 Growth 시작이 다시 전달된다(S15P31E101-816).
 */
@Service
@RequiredArgsConstructor
public class MemberOnboardingService {

    private final MemberRepository memberRepository;
    private final MemberClock clock;
    private final DurableEventPublisher eventPublisher;

    @Transactional
    public Member completeOnboarding(Long memberId, ProfileCommand command) {
        Member member =
                memberRepository
                        .findByIdForUpdate(memberId)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.NOT_FOUND, "회원을 찾을 수 없다"));
        // 신체 정보를 닉네임보다 먼저 확인한다. 둘 다 틀리면 신체 정보 오류가 나간다(-33과 같은 순서)
        BodyInfo bodyInfo = command.toBodyInfo(clock.today());
        // 저장하는 시각과 이벤트의 날짜가 자정에 어긋나지 않게 지금을 한 번만 읽는다(S15P31E101-816 D2)
        LocalDateTime now = clock.now();
        member.completeOnboarding(command.toNickname(), bodyInfo, command.healthGoal(), now);
        eventPublisher.publish(new MemberOnboarded(member.getId(), now.toLocalDate()));
        return member;
    }
}
