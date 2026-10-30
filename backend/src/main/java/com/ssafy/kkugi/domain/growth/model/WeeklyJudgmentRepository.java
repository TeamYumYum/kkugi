package com.ssafy.kkugi.domain.growth.model;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WeeklyJudgmentRepository extends JpaRepository<WeeklyJudgment, Long> {

    boolean existsByMemberIdAndWeekStartDate(Long memberId, LocalDate weekStartDate);

    /**
     * 복구할 그 주의 기록. 복구는 행을 더 쌓지 않고 이 행을 갱신한다(2.2절 14번). 비어 있으면 결과보다 복구가 먼저 도착한 것이고, 그때는 달성으로 새로
     * 보관한다(설계 4).
     *
     * <p>행 잠금을 걸지 않는다. 회원별 순서는 {@code growth_member_lock}이 이미 잡아 두었다(설계 9).
     */
    Optional<WeeklyJudgment> findByMemberIdAndWeekStartDate(Long memberId, LocalDate weekStartDate);

    /** 운동 스트릭을 다시 셀 때 읽는 그 회원의 주간 판정 기록 전체. 유일 키가 member_id로 시작해 인덱스를 탄다. */
    List<WeeklyJudgment> findAllByMemberIdOrderByWeekStartDateAsc(Long memberId);

    List<WeeklyJudgment> findAllByMemberIdAndWeekStartDateBetweenOrderByWeekStartDateAsc(
            Long memberId, LocalDate from, LocalDate to);

    /**
     * 탈퇴한 회원의 주간 판정 기록 전부를 지운다(REQ-MEMBER-10, Q-NF-04, S15P31E101-285). 지운 행 수를 돌려준다. 다시 불러도 지울 행이
     * 없을 뿐 실패하지 않는다.
     */
    @Modifying
    @Query("delete from WeeklyJudgment e where e.memberId = :memberId")
    int deleteAllOfMember(@Param("memberId") Long memberId);
}
