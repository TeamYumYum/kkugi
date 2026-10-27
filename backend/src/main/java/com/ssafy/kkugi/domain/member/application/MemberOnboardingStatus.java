package com.ssafy.kkugi.domain.member.application;

import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.domain.member.model.MemberStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 회원이 온보딩을 마쳤는가, 탈퇴했는가. 온보딩 전 회원 차단이 요청마다 부른다(REQ-MEMBER-07·10). 탈퇴 여부는 온보딩을 마치지 않은 요청에서만 읽는다. 탈퇴하면
 * 온보딩 시각이 비므로 탈퇴 회원은 온보딩을 마치지 않은 쪽으로 나온다.
 */
@Service
@RequiredArgsConstructor
public class MemberOnboardingStatus {

    private final MemberRepository memberRepository;

    /** 회원이 없거나 탈퇴했으면 거짓이다. */
    public boolean isOnboarded(Long memberId) {
        return memberRepository.existsByIdAndOnboardedAtIsNotNull(memberId);
    }

    /** 회원이 없으면 거짓이다. */
    public boolean isWithdrawn(Long memberId) {
        return memberRepository.existsByIdAndStatus(memberId, MemberStatus.DEACTIVATED);
    }
}
