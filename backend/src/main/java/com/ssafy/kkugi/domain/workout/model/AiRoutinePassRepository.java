package com.ssafy.kkugi.domain.workout.model;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 이용권 잔액(ADR-0038). */
public interface AiRoutinePassRepository extends JpaRepository<AiRoutinePass, Long> {

    /** 더한다. 0이면 회원의 줄이 아직 없다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            "update AiRoutinePass p set p.balance = p.balance + :quantity"
                    + " where p.memberId = :memberId")
    int add(@Param("memberId") Long memberId, @Param("quantity") int quantity);

    /** 한 장 쓴다. 0이면 남은 이용권이 없다. 동시에 불러도 잔액보다 많이 쓰지 못한다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            "update AiRoutinePass p set p.balance = p.balance - 1"
                    + " where p.memberId = :memberId and p.balance > 0")
    int useOne(@Param("memberId") Long memberId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from AiRoutinePass p where p.memberId = :memberId")
    int deleteAllOwnedBy(@Param("memberId") Long memberId);
}
