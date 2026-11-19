package com.ssafy.kkugi.domain.member.model;

import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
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

    @Query(
            """
            select count(s) > 0 from SocialAccount s
            where s.member.id = :memberId and s.provider = :provider
              and lower(s.email) like concat('%@', :domain)
            """)
    boolean existsBySocialEmailDomain(
            @Param("memberId") long memberId,
            @Param("provider") SocialProvider provider,
            @Param("domain") String domain);

    boolean existsByIdAndOnboardedAtIsNotNull(Long id);

    boolean existsByIdAndStatus(Long id, MemberStatus status);

    /** 그 시각 이후(같은 시각 포함)에 탈퇴한 회원의 ID. 탈퇴 회원 데이터 정리 작업이 대상을 고를 때 쓴다(S15P31E101-290). */
    @Query(
            "select m.id from Member m where m.status = :status and m.deactivatedAt >= :since"
                    + " order by m.id")
    List<Long> findIdsByStatusSince(
            @Param("status") MemberStatus status, @Param("since") LocalDateTime since);

    /** 쓰기 잠금으로 읽는다. 같은 회원의 온보딩이 겹치면 뒤쪽은 앞쪽이 커밋할 때까지 기다린 뒤 온보딩 완료 상태를 읽는다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Member m where m.id = :id")
    Optional<Member> findByIdForUpdate(@Param("id") Long id);
}
