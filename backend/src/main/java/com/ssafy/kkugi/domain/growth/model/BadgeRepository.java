package com.ssafy.kkugi.domain.growth.model;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BadgeRepository extends JpaRepository<Badge, Long> {
    List<Badge> findAllByOrderByCategoryAscThresholdAscCodeAsc();

    List<Badge> findAllByCategoryAndConditionKindOrderByThresholdAsc(
            String category, String conditionKind);
}
