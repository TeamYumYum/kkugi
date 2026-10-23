package com.ssafy.kkugi.domain.workout.model;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RoutineRepository extends JpaRepository<Routine, Long> {
    Optional<Routine> findByIdAndMemberId(Long id, Long memberId);

    @Query(
            "select distinct r from Routine r left join fetch r.exercises where r.memberId = :memberId order by r.id")
    List<Routine> findAllOwnedWithExercises(@Param("memberId") Long memberId);

    @Query(
            "select distinct e from RoutineExercise e left join fetch e.targets where e.routine.memberId = :memberId")
    List<RoutineExercise> findAllOwnedExercisesWithTargets(@Param("memberId") Long memberId);

    /** 자식 컬렉션을 join하지 않고 루트 하나를 잠가 같은 루틴의 수정·삭제를 직렬화한다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Routine r where r.id = :id and r.memberId = :memberId")
    Optional<Routine> findOwnedForUpdate(@Param("id") Long id, @Param("memberId") Long memberId);
}
