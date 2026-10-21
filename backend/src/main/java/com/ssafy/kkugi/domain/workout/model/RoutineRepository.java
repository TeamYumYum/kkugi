package com.ssafy.kkugi.domain.workout.model;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RoutineRepository extends JpaRepository<Routine, Long> {
    Optional<Routine> findByIdAndMemberId(Long id, Long memberId);

    /** 자식 컬렉션을 join하지 않고 루트 하나를 잠가 같은 루틴의 수정·삭제를 직렬화한다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Routine r where r.id = :id and r.memberId = :memberId")
    Optional<Routine> findOwnedForUpdate(@Param("id") Long id, @Param("memberId") Long memberId);
}
