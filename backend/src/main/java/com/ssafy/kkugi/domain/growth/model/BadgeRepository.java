package com.ssafy.kkugi.domain.growth.model;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BadgeRepository extends JpaRepository<Badge, Long> {
    @Query(
            "select b from Badge b where b.conditionKind = 'FIRST_RECORD'"
                    + " and not exists (select e.id from MemberBadge e"
                    + " where e.memberId = :memberId and e.badge = b)")
    List<Badge> findUnawardedFirstRecords(@Param("memberId") Long memberId);

    /** 저장한 분류의 미지급 첫 기록 뱃지만 읽는다. 저장 시점 지급은 방금 저장한 분류만 보면 된다. */
    @Query(
            "select b from Badge b where b.conditionKind = 'FIRST_RECORD'"
                    + " and b.category = :category"
                    + " and not exists (select e.id from MemberBadge e"
                    + " where e.memberId = :memberId and e.badge = b)")
    List<Badge> findUnawardedFirstRecordsByCategory(
            @Param("memberId") Long memberId, @Param("category") String category);

    @Query(
            "select b from Badge b where b.conditionKind = :kind"
                    + " and not exists (select e.id from MemberBadge e"
                    + " where e.memberId = :memberId and e.badge = b)")
    List<Badge> findUnawardedByConditionKind(
            @Param("memberId") Long memberId, @Param("kind") String kind);

    List<Badge> findAllByOrderByCategoryAscThresholdAscCodeAsc();

    List<Badge> findAllByCategoryAndConditionKindOrderByThresholdAsc(
            String category, String conditionKind);
}
