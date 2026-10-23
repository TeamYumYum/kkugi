package com.ssafy.kkugi.domain.workout.model;

import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface WorkoutScheduleRepository extends JpaRepository<WorkoutSchedule, Long> {
    Optional<WorkoutSchedule> findByIdAndMemberId(Long id, Long memberId);

    List<WorkoutSchedule> findByMemberIdAndScheduledDateOrderByIdAsc(Long memberId, LocalDate date);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from WorkoutSchedule s where s.id = :id and s.memberId = :memberId")
    Optional<WorkoutSchedule> findOwnedForUpdate(
            @Param("id") Long id, @Param("memberId") Long memberId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from WorkoutSchedule s where s.routineId = :routineId order by s.id")
    List<WorkoutSchedule> findByRoutineIdForUpdate(@Param("routineId") Long routineId);
}
