package com.ssafy.kkugi.domain.member.application;

import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 인공 트래픽 회원 여부 공개 조회(ADR-0008). Coaching이 주간 리포트 대상을 고를 때 부른다(S15P31E101-791).
 *
 * <p>인공 회원은 로그인 제공자가 {@code EMAIL_DEV}이고 이메일 도메인이 {@code synthetic.kkugi.test}인 회원이다. 대소문자는 구분하지
 * 않는다 (docs/operations/synthetic-traffic.md 5장).
 */
@Service
@RequiredArgsConstructor
public class MemberSyntheticQueryService {
    private static final String SYNTHETIC_DOMAIN = "synthetic.kkugi.test";

    private final MemberRepository members;

    /** 회원이나 소셜 계정이 없으면 거짓이다. */
    @Transactional(readOnly = true)
    public boolean isSynthetic(long memberId) {
        return members.existsBySocialEmailDomain(
                memberId, SocialProvider.EMAIL_DEV, SYNTHETIC_DOMAIN);
    }
}
