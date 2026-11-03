package com.ssafy.kkugi.domain.coaching.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 마지막 끼니 추천 저장소(REQ-COACH-08, S15P31E101-474). */
public interface LastMealRecommendationRepository
        extends JpaRepository<LastMealRecommendation, Long> {
    /** 회원·날짜의 추천을 찾는다(REQ-COACH-08, S15P31E101-474). */
    Optional<LastMealRecommendation> findByMemberIdAndRecommendationDate(
            Long memberId, LocalDate recommendationDate);

    /** 회원·날짜의 추천이 있는지 확인한다(REQ-COACH-08, S15P31E101-474). */
    boolean existsByMemberIdAndRecommendationDate(Long memberId, LocalDate recommendationDate);

    /** 기준 시각까지 재시도할 대기 행을 찾는다(REQ-COACH-08, S15P31E101-474). */
    @Query(
            "select r from LastMealRecommendation r where r.status = com.ssafy.kkugi.domain.coaching.model.LastMealRecommendationStatus.RETRY_PENDING and r.nextAttemptAt <= :now")
    List<LastMealRecommendation> findDueRetries(@Param("now") LocalDateTime now);

    /** 하루 목표 다음에 추천을 잠근다(S15P31E101-476 D5). */
    @org.springframework.data.jpa.repository.Lock(
            jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select r from LastMealRecommendation r where r.memberId = :memberId and r.recommendationDate = :date")
    Optional<LastMealRecommendation> findForUpdate(
            @Param("memberId") Long memberId, @Param("date") LocalDate date);

    /** 회원의 추천을 모두 지우고 삭제 수를 돌려준다(REQ-COACH-08, S15P31E101-474). */
    @Modifying
    @Query("delete from LastMealRecommendation r where r.memberId = :memberId")
    int deleteAllOfMember(@Param("memberId") Long memberId);

    /** 추천을 저장한다(REQ-COACH-08, S15P31E101-474). */
    @Override
    <S extends LastMealRecommendation> S save(S recommendation);
}
