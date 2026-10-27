package com.ssafy.kkugi.domain.member.application;

import com.ssafy.kkugi.domain.member.event.MemberWithdrawn;
import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 탈퇴의 DB 쓰기(REQ-MEMBER-10). 회원을 쓰기 잠금으로 읽으므로 같은 회원의 탈퇴가 겹치면 뒤쪽은 앞쪽의 커밋을 기다린 뒤 이미 탈퇴한 회원을 읽고 아무것도
 * 바꾸지 않는다. 그래서 이벤트는 회원 하나에 한 번만 나가고, 이 트랜잭션이 커밋된 뒤에만 구독자에게 전달된다(ADR-0008).
 */
@Service
@RequiredArgsConstructor
public class MemberWithdrawer {

    private final MemberRepository memberRepository;
    private final MemberClock clock;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * @return 이번 호출로 탈퇴했는가. 이미 탈퇴했으면 거짓이다
     */
    @Transactional
    public boolean withdraw(Long memberId) {
        Member member =
                memberRepository
                        .findByIdForUpdate(memberId)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.NOT_FOUND, "회원을 찾을 수 없다"));
        boolean withdrawn = member.withdraw(clock.now());
        if (withdrawn) {
            eventPublisher.publishEvent(new MemberWithdrawn(member.getId()));
        }
        return withdrawn;
    }
}
