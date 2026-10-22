package com.ssafy.kkugi.domain.coaching.model;

import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DailyGoalRepository extends JpaRepository<DailyGoal, Long> {

    Optional<DailyGoal> findByMemberIdAndGoalDate(Long memberId, LocalDate goalDate);

    /**
     * 판정할 하루 목표를 행 잠금으로 읽는다. 서버 시작 때 판정과 자정 판정이 겹쳐도 같은 날을 두 번 판정하지 않게 한다. 뒤에 온 쪽은 앞쪽이 커밋할 때까지 기다린 뒤
     * 이미 판정된 목표를 읽는다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from DailyGoal g where g.id = :id")
    Optional<DailyGoal> findForJudgmentById(@Param("id") Long id);
}
