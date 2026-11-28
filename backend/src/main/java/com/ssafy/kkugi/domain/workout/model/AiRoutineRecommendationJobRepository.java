package com.ssafy.kkugi.domain.workout.model;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * AI 루틴 추천 작업의 등록과 조회(S15P31E101-807). 상태 전이는 {@link AiRoutineRecommendationJobLeaseRepository}가
 * 맡는다.
 */
public interface AiRoutineRecommendationJobRepository
        extends JpaRepository<AiRoutineRecommendationJob, Long> {

    /** 같은 등록 키로 이미 만든 작업. 멱등 등록에 쓴다. */
    Optional<AiRoutineRecommendationJob> findByMemberIdAndClientRequestId(
            Long memberId, String clientRequestId);

    /** 회원 소유를 함께 확인한다. 다른 회원의 작업은 없는 작업과 같다. */
    Optional<AiRoutineRecommendationJob> findByIdAndMemberId(Long id, Long memberId);

    long countByMemberIdAndStatusIn(
            Long memberId, Collection<AiRoutineRecommendationJobStatus> statuses);

    /** 회원의 진행 중 작업 수. DB 제약 때문에 0이나 1이다. */
    default long countActiveByMemberId(Long memberId) {
        return countByMemberIdAndStatusIn(
                memberId,
                List.of(
                        AiRoutineRecommendationJobStatus.PENDING,
                        AiRoutineRecommendationJobStatus.RUNNING));
    }

    /** 상태별 작업 수. 워커의 대기 작업 지표에 쓴다. */
    long countByStatus(AiRoutineRecommendationJobStatus status);

    /** 그 상태에서 가장 먼저 등록된 작업의 등록 시각(한국 시간). 없으면 빈 값이다. 워커의 대기 시간 지표에 쓴다. */
    @Query("select min(j.createdAt) from AiRoutineRecommendationJob j where j.status = :status")
    Optional<LocalDateTime> findOldestCreatedAt(
            @Param("status") AiRoutineRecommendationJobStatus status);

    /**
     * 탈퇴 회원의 작업을 지운다. 작업 행이 추천 행을 참조하므로 {@link
     * AiRoutineRecommendationRepository#deleteAllOwnedBy(Long)}보다 먼저 불러야 한다.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from AiRoutineRecommendationJob j where j.memberId = :memberId")
    int deleteAllOwnedBy(@Param("memberId") Long memberId);
}
