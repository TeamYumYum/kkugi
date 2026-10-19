package com.ssafy.kkugi.domain.member.application;

import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.domain.member.model.SocialAccount;
import com.ssafy.kkugi.domain.member.model.SocialAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 첫 로그인으로 회원을 만든다. 이 메서드가 Member 로그인 흐름의 유일한 쓰기 트랜잭션이다. 회원과 소셜 계정을 한 트랜잭션에서 저장하고 즉시 flush하므로, 같은 소셜
 * 계정이 동시에 두 번 들어와 유일 제약에 걸리면 {@code DataIntegrityViolationException}이 호출자에게 돌아가고 이 트랜잭션은 통째로
 * 롤백된다(회원 행도 남지 않는다). 호출자는 트랜잭션 밖이라 상대가 커밋한 회원을 다시 조회할 수 있다.
 */
@Service
@RequiredArgsConstructor
public class MemberRegistrar {

    private final MemberRepository memberRepository;
    private final SocialAccountRepository socialAccountRepository;

    @Transactional
    public Member register(SocialIdentity identity) {
        Member member = memberRepository.save(Member.register());
        socialAccountRepository.saveAndFlush(
                SocialAccount.link(
                        member, identity.provider(), identity.providerUserId(), identity.email()));
        return member;
    }
}
