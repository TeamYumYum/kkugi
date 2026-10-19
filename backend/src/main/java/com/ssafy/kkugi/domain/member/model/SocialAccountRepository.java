package com.ssafy.kkugi.domain.member.model;

import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SocialAccountRepository extends JpaRepository<SocialAccount, Long> {

    /** 로그인 흐름은 트랜잭션 밖에서 회원을 읽으므로 소셜 계정과 회원을 한 번에 가져온다. */
    @EntityGraph(attributePaths = "member")
    Optional<SocialAccount> findByProviderAndProviderUserId(
            SocialProvider provider, String providerUserId);
}
