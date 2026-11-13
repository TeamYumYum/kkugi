package com.ssafy.kkugi.domain.coaching.model;

import java.util.List;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

/** 추천별 항목을 한 번에 읽고 부모보다 먼저 삭제한다(S15P31E101-583). */
public interface LastMealRecommendationItemRepository
        extends JpaRepository<LastMealRecommendationItem, Long> {
    List<LastMealRecommendationItem> findByRecommendationIdOrderByRefreshNoAscSeqAsc(
            Long recommendationId);

    @Modifying
    @Query(
            "delete from LastMealRecommendationItem i where i.recommendationId in (select r.id from LastMealRecommendation r where r.memberId = :memberId)")
    int deleteAllOfMember(@Param("memberId") Long memberId);

    /** 관리자 수동 실행이 다시 만들기 전에 추천 하나의 것을 지운다(S15P31E101-671 D5). */
    @Modifying
    @Query("delete from LastMealRecommendationItem i where i.recommendationId = :recommendationId")
    int deleteByRecommendation(@Param("recommendationId") Long recommendationId);
}
