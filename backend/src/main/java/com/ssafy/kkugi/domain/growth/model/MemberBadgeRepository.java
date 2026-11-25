package com.ssafy.kkugi.domain.growth.model;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MemberBadgeRepository extends JpaRepository<MemberBadge, Long> {
    boolean existsByMemberIdAndBadgeId(Long memberId, Long badgeId);

    List<MemberBadge> findAllByMemberIdOrderByIdAsc(Long memberId);

    /** 한 분류의 첫 기록 뱃지 가운데 획득 시각이 기준 시각과 같거나 늦은 것만 읽는다. 뱃지 정의를 함께 읽어 트랜잭션 밖에서 지연 로딩하지 않게 한다. */
    @Query(
            "select e from MemberBadge e join fetch e.badge b where e.memberId = :memberId"
                    + " and b.conditionKind = 'FIRST_RECORD' and b.category = :category"
                    + " and e.earnedAt >= :since order by e.id asc")
    List<MemberBadge> findFirstRecordsEarnedSince(
            @Param("memberId") Long memberId,
            @Param("category") String category,
            @Param("since") LocalDateTime since);

    /** 획득 시각이 기준 시각과 같거나 늦은 이 회원의 획득 사실. 뱃지 정의를 함께 읽는다. 보상 대사(S15P31E101-804)가 쓴다. */
    @Query(
            "select e from MemberBadge e join fetch e.badge where e.memberId = :memberId"
                    + " and e.earnedAt >= :since order by e.id asc")
    List<MemberBadge> findEarnedSince(
            @Param("memberId") Long memberId, @Param("since") LocalDateTime since);

    @Modifying
    @Query("delete from MemberBadge e where e.memberId = :memberId")
    int deleteAllOfMember(@Param("memberId") Long memberId);
}
