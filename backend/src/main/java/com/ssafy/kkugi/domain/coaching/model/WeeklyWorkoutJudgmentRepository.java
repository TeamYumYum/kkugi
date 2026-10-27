package com.ssafy.kkugi.domain.coaching.model;

import java.time.LocalDate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WeeklyWorkoutJudgmentRepository
        extends JpaRepository<WeeklyWorkoutJudgment, Long> {

    boolean existsByMemberIdAndWeekStartDate(Long memberId, LocalDate weekStartDate);

    /**
     * 탈퇴한 회원의 주간 운동 판정 전부를 지운다(REQ-MEMBER-10, Q-NF-04, S15P31E101-285). 지운 행 수를 돌려준다. 다시 불러도 지울 행이
     * 없을 뿐 실패하지 않는다.
     */
    @Modifying
    @Query("delete from WeeklyWorkoutJudgment e where e.memberId = :memberId")
    int deleteAllOfMember(@Param("memberId") Long memberId);
}
