package com.ssafy.kkugi.domain.member.model;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MemberRepository extends JpaRepository<Member, Long> {

    /** 소셜 신원으로 회원을 찾는다. 소셜 계정은 회원 묶음 안에 있어 회원 저장소로만 찾는다(모델 문서 2.2). */
    @Query(
            "select m from Member m join SocialAccount s on s.member = m"
                    + " where s.provider = :provider and s.providerUserId = :providerUserId")
    Optional<Member> findBySocialIdentity(
            @Param("provider") SocialProvider provider,
            @Param("providerUserId") String providerUserId);
}
