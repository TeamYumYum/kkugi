package com.ssafy.kkugi.domain.member.application;

import com.ssafy.kkugi.domain.member.model.MemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 회원이 온보딩을 마쳤는가. 온보딩 전 회원 차단이 요청마다 부른다(REQ-MEMBER-07). 회원이 없으면 거짓이다. */
@Service
@RequiredArgsConstructor
public class MemberOnboardingStatus {

    private final MemberRepository memberRepository;

    public boolean isOnboarded(Long memberId) {
        return memberRepository.existsByIdAndOnboardedAtIsNotNull(memberId);
    }
}
