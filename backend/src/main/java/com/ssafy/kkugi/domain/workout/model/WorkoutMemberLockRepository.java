package com.ssafy.kkugi.domain.workout.model;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WorkoutMemberLockRepository extends JpaRepository<WorkoutMemberLock, Long> {

    boolean existsByMemberId(Long memberId);

    /** 회원의 저장 순서를 잡는 행 잠금. 먼저 잡은 트랜잭션이 끝날 때까지 뒤에 온 쪽이 기다린다. 행이 없으면 비어 있는 값이 돌아온다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from WorkoutMemberLock l where l.memberId = :memberId")
    Optional<WorkoutMemberLock> findForUpdateByMemberId(@Param("memberId") Long memberId);

    /** 탈퇴 회원의 잠금 행을 지운다. 잠금을 잡은 정리 트랜잭션의 마지막에 부른다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from WorkoutMemberLock l where l.memberId = :memberId")
    int deleteAllOwnedBy(@Param("memberId") Long memberId);
}
