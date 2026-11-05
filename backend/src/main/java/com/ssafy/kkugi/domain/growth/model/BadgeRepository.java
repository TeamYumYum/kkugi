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

    List<Badge> findAllByOrderByCategoryAscThresholdAscCodeAsc();

    List<Badge> findAllByCategoryAndConditionKindOrderByThresholdAsc(
            String category, String conditionKind);
}
