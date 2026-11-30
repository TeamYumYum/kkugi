package com.ssafy.kkugi.domain.workout.model;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AiRoutineRecommendationRepository
        extends JpaRepository<AiRoutineRecommendation, Long> {
    Optional<AiRoutineRecommendation> findByIdAndMemberId(Long id, Long memberId);

    long countByMemberIdAndWeekStartDate(Long memberId, LocalDate weekStartDate);

    List<AiRoutineRecommendation> findAllByMemberIdAndWeekStartDateOrderByOrdinalAsc(
            Long memberId, LocalDate weekStartDate);

    /**
     * 탈퇴 회원의 AI 추천을 지운다(S15P31E101-573). 작업 행이 추천을 참조하므로 {@link
     * AiRoutineRecommendationJobRepository#deleteAllOwnedBy(Long)}보다 뒤에 부른다(S15P31E101-807).
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from AiRoutineRecommendation r where r.memberId = :memberId")
    int deleteAllOwnedBy(@Param("memberId") Long memberId);
}
