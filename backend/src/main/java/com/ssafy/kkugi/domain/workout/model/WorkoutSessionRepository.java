package com.ssafy.kkugi.domain.workout.model;

import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WorkoutSessionRepository extends JpaRepository<WorkoutSession, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from WorkoutSession s where s.clientUuid = :uuid")
    Optional<WorkoutSession> findLockedByClientUuid(@Param("uuid") String uuid);

    /** 종료 시각이 [from, to)인 본인의 삭제되지 않은 기록. 인덱스 (member_id, deleted_at)로 세션을 고른다. */
    @Query(
            "select new com.ssafy.kkugi.domain.workout.model.WorkoutRecordSummary(s.id, s.clientUuid, r.routineId, r.routineNameSnapshot, r.scheduledDateSnapshot, r.startedAt, r.endedAt)"
                    + " from WorkoutRecord r join r.session s"
                    + " where s.memberId = :memberId and s.deletedAt is null and r.endedAt >= :from and r.endedAt < :to"
                    + " order by r.endedAt, s.id")
    List<WorkoutRecordSummary> findOwnedSummaries(
            @Param("memberId") Long memberId,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to);

    @Query(
            "select s from WorkoutSession s join fetch s.record r left join fetch r.exercises"
                    + " where s.id = :id and s.memberId = :memberId and s.deletedAt is null")
    Optional<WorkoutSession> findOwnedWithExercises(
            @Param("id") Long id, @Param("memberId") Long memberId);

    @Query(
            "select e from WorkoutRecordExercise e left join fetch e.sets where e.record.session.id = :sessionId")
    List<WorkoutRecordExercise> findExercisesWithSets(@Param("sessionId") Long sessionId);
}
