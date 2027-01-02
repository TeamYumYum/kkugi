package com.ssafy.kkugi.domain.coaching.model;

import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DailyGoalRepository extends JpaRepository<DailyGoal, Long> {

    Optional<DailyGoal> findByMemberIdAndGoalDate(Long memberId, LocalDate goalDate);

    List<DailyGoal> findByMemberIdAndGoalDateBetween(Long memberId, LocalDate from, LocalDate to);

    /** 회원 묶음의 그날 하루 목표. 아직 만들지 않은 회원은 빠진다. */
    List<DailyGoal> findByMemberIdInAndGoalDate(Collection<Long> memberIds, LocalDate goalDate);

    /**
     * 판정할 하루 목표를 행 잠금으로 읽는다. 서버 시작 때 판정과 자정 판정이 겹쳐도 같은 날을 두 번 판정하지 않게 한다. 뒤에 온 쪽은 앞쪽이 커밋할 때까지 기다린 뒤
     * 이미 판정된 목표를 읽는다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from DailyGoal g where g.id = :id")
    Optional<DailyGoal> findForJudgmentById(@Param("id") Long id);

    /**
     * 회원·날짜의 하루 목표를 행 잠금으로 읽는다. 다시 계산이 오늘 목표를 바꿀 때 자정 판정과 같은 잠금을 써서, 판정이 먼저 커밋되면 판정된 목표를 읽고 바꾸지
     * 않는다(플랜 S15P31E101-313 D4).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from DailyGoal g where g.memberId = :memberId and g.goalDate = :goalDate")
    Optional<DailyGoal> findForUpdate(
            @Param("memberId") Long memberId, @Param("goalDate") LocalDate goalDate);

    /**
     * 탈퇴한 회원의 하루 목표 전부를 지운다(REQ-MEMBER-10, Q-NF-04, S15P31E101-285). 지운 행 수를 돌려준다. 다시 불러도 지울 행이 없을
     * 뿐 실패하지 않는다.
     */
    @Modifying
    @Query("delete from DailyGoal e where e.memberId = :memberId")
    int deleteAllOfMember(@Param("memberId") Long memberId);
}
