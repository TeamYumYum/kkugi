package com.ssafy.kkugi.domain.growth.model;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MemberBadgeRepository extends JpaRepository<MemberBadge, Long> {
    boolean existsByMemberIdAndBadgeId(Long memberId, Long badgeId);

    List<MemberBadge> findAllByMemberIdOrderByIdAsc(Long memberId);

    @Modifying
    @Query("delete from MemberBadge e where e.memberId = :memberId")
    int deleteAllOfMember(@Param("memberId") Long memberId);
}
