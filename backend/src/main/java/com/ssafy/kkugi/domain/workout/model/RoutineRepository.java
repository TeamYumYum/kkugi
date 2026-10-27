package com.ssafy.kkugi.domain.workout.model;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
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

    /** 탈퇴 회원의 루틴 세트 목표를 지운다(S15P31E101-284). 루틴 종목보다 먼저 지운다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            "delete from RoutineSetTarget t where t.routineExercise.id in"
                    + " (select e.id from RoutineExercise e where e.routine.memberId = :memberId)")
    int deleteTargetsOwnedBy(@Param("memberId") Long memberId);

    /** 탈퇴 회원의 루틴 종목을 지운다(S15P31E101-284). 루틴보다 먼저 지운다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            "delete from RoutineExercise e where e.routine.id in"
                    + " (select r.id from Routine r where r.memberId = :memberId)")
    int deleteExercisesOwnedBy(@Param("memberId") Long memberId);

    /** 탈퇴 회원의 루틴을 지운다(S15P31E101-284). 일정·목표·종목을 지운 뒤에 부른다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from Routine r where r.memberId = :memberId")
    int deleteAllOwnedBy(@Param("memberId") Long memberId);
}
