package com.ssafy.kkugi.domain.coaching.model;

import java.time.LocalDate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PlanAdjustmentRepository extends JpaRepository<PlanAdjustment, Long> {

    /** 그 주에 이미 재조정했는가. 배치가 회원을 건너뛸 때 쓴다(구현 기준 4.2). */
    boolean existsByMemberIdAndWeekStartDate(Long memberId, LocalDate weekStartDate);

    /** 탈퇴한 회원의 재조정 기록을 지운다(REQ-MEMBER-10). 다시 불러도 실패하지 않는다. */
    @Modifying
    @Query("delete from PlanAdjustment e where e.memberId = :memberId")
    int deleteAllOfMember(@Param("memberId") Long memberId);
}
