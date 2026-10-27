package com.ssafy.kkugi.domain.growth.model;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DailyJudgmentRepository extends JpaRepository<DailyJudgment, Long> {

    boolean existsByMemberIdAndGoalDate(Long memberId, LocalDate goalDate);

    /** 식단 스트릭을 다시 셀 때 읽는 그 회원의 하루 판정 기록 전체. 유일 키가 member_id로 시작해 인덱스를 탄다. */
    List<DailyJudgment> findAllByMemberIdOrderByGoalDateAsc(Long memberId);

    /** 기간 안의 하루 판정 기록. 성장 조회의 "이번 주" 칸에 쓴다(S15P31E101-143). */
    List<DailyJudgment> findAllByMemberIdAndGoalDateBetweenOrderByGoalDateAsc(
            Long memberId, LocalDate from, LocalDate to);

    /**
     * 탈퇴한 회원의 하루 판정 기록 전부를 지운다(REQ-MEMBER-10, Q-NF-04, S15P31E101-285). 지운 행 수를 돌려준다. 다시 불러도 지울 행이
     * 없을 뿐 실패하지 않는다.
     */
    @Modifying
    @Query("delete from DailyJudgment e where e.memberId = :memberId")
    int deleteAllOfMember(@Param("memberId") Long memberId);
}
