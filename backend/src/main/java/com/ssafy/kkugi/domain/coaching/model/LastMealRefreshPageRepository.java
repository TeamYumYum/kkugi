package com.ssafy.kkugi.domain.coaching.model;

import java.util.List;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

/** 다시 추천 장의 조회와 탈퇴 삭제를 맡는다(S15P31E101-513 D1). */
public interface LastMealRefreshPageRepository extends JpaRepository<LastMealRefreshPage, Long> {
    /** 장 생성 순서로 조회한다(S15P31E101-513 D9). */
    List<LastMealRefreshPage> findByRecommendationIdOrderByCreatedAtAscRefreshNoAsc(
            Long recommendationId);

    /** 부모 추천보다 먼저 회원의 장을 삭제한다(S15P31E101-513 T17). */
    @Modifying
    @Query(
            "delete from LastMealRefreshPage p where p.recommendationId in (select r.id from LastMealRecommendation r where r.memberId = :memberId)")
    int deleteAllOfMember(@Param("memberId") Long memberId);

    /** 관리자 수동 실행이 다시 만들기 전에 추천 하나의 것을 지운다(S15P31E101-671 D5). */
    @Modifying
    @Query("delete from LastMealRefreshPage p where p.recommendationId = :recommendationId")
    int deleteByRecommendation(@Param("recommendationId") Long recommendationId);
}
