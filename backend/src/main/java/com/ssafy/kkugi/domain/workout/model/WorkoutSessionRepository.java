package com.ssafy.kkugi.domain.workout.model;

import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WorkoutSessionRepository extends JpaRepository<WorkoutSession, Long> {
    /** 본인의 삭제되지 않은 수행 기록에서 완료 세트의 볼륨을 기록별로 합산한다. */
    @Query(
            "select sum(st.weightKg * st.reps)"
                    + " from WorkoutRecordSet st join st.exercise e join e.record r join r.session s"
                    + " where s.memberId = :memberId and s.deletedAt is null"
                    + " and e.composition = com.ssafy.kkugi.domain.workout.model.WorkoutRecordComposition.PERFORMED"
                    + " and st.status = com.ssafy.kkugi.domain.workout.model.WorkoutRecordSetStatus.COMPLETED"
                    + " and st.weightKg is not null and st.reps is not null"
                    + " group by r.id")
    List<BigDecimal> findOwnedVolumeTotals(@Param("memberId") Long memberId);

    boolean existsByClientUuid(String clientUuid);

    /** 이미 있는 세션만 잠근다. 없는 UUID로 부르면 빈 구간이 잠겨 다른 저장의 INSERT와 데드락이 날 수 있다. */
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

    /**
     * 기록 목록용으로 본인 세션들의 종료 당시 구성 종목과 종목마다 완료 세트 수를 읽는다(S15P31E101-643). 세션 수와 관계없이 쿼리 한 번이다. 세션 ID는
     * 목록 요약에서 온 것이지만 회원 ID로도 한 번 더 거른다.
     */
    @Query(
            "select new com.ssafy.kkugi.domain.workout.model.WorkoutRecordPerformedExercise(s.id, e.exerciseId, e.exerciseName, e.sortOrder,"
                    + " sum(case when st.status = com.ssafy.kkugi.domain.workout.model.WorkoutRecordSetStatus.COMPLETED then 1L else 0L end))"
                    + " from WorkoutRecordExercise e join e.record r join r.session s left join e.sets st"
                    + " where s.memberId = :memberId and s.id in :sessionIds"
                    + " and e.composition = com.ssafy.kkugi.domain.workout.model.WorkoutRecordComposition.PERFORMED"
                    + " group by s.id, e.id, e.exerciseId, e.exerciseName, e.sortOrder"
                    + " order by s.id, e.sortOrder")
    List<WorkoutRecordPerformedExercise> findOwnedPerformedExercises(
            @Param("memberId") Long memberId, @Param("sessionIds") List<Long> sessionIds);

    /**
     * 종료 시각이 [from, to)인 본인의 삭제되지 않은 기록을 종목마다 세트 수로 집계한다. 기록·종목 수와 관계없이 쿼리 한 번이다. 저장된 기록에는 완료 세트가
     * 있는 수행 종목이 반드시 있으므로 기록이 결과에서 빠지지 않는다.
     */
    @Query(
            "select new com.ssafy.kkugi.domain.workout.model.WorkoutExerciseSetTally(s.id, r.endedAt, s.createdAt, e.composition, e.sortOrder, e.originStartOrder, e.skipped,"
                    + " count(st), sum(case when st.status = com.ssafy.kkugi.domain.workout.model.WorkoutRecordSetStatus.COMPLETED then 1L else 0L end))"
                    + " from WorkoutRecordExercise e join e.record r join r.session s left join e.sets st"
                    + " where s.memberId = :memberId and s.deletedAt is null and r.endedAt >= :from and r.endedAt < :to"
                    + " group by s.id, r.endedAt, s.createdAt, e.id, e.composition, e.sortOrder, e.originStartOrder, e.skipped")
    List<WorkoutExerciseSetTally> findOwnedSetTallies(
            @Param("memberId") Long memberId,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to);

    /**
     * 종목별 최근 수행 기록의 후보(D30, S15P31E101-384). 본인의 삭제되지 않은 기록에서 종료 구성의 종목 가운데 완료 세트가 있는 것만, 시작 시각
     * 내림차순·세션 ID 내림차순·종목 순번 오름차순으로 준다. 종목마다 첫 줄이 고를 기록이다.
     */
    @Query(
            "select new com.ssafy.kkugi.domain.workout.model.WorkoutRecentCandidate(e.id, e.exerciseId, s.id, s.clientUuid, r.startedAt, r.endedAt)"
                    + " from WorkoutRecordExercise e join e.record r join r.session s"
                    + " where s.memberId = :memberId and s.deletedAt is null"
                    + " and e.composition = com.ssafy.kkugi.domain.workout.model.WorkoutRecordComposition.PERFORMED"
                    + " and e.exerciseId in :exerciseIds"
                    + " and exists (select 1 from WorkoutRecordSet st where st.exercise = e"
                    + " and st.status = com.ssafy.kkugi.domain.workout.model.WorkoutRecordSetStatus.COMPLETED)"
                    + " order by r.startedAt desc, s.id desc, e.sortOrder")
    List<WorkoutRecentCandidate> findOwnedRecentCandidates(
            @Param("memberId") Long memberId, @Param("exerciseIds") List<Long> exerciseIds);

    @Query("select e from WorkoutRecordExercise e left join fetch e.sets where e.id in :ids")
    List<WorkoutRecordExercise> findExercisesWithSetsByIds(@Param("ids") List<Long> ids);

    @Query(
            "select s from WorkoutSession s join fetch s.record r left join fetch r.exercises"
                    + " where s.id = :id and s.memberId = :memberId and s.deletedAt is null")
    Optional<WorkoutSession> findOwnedWithExercises(
            @Param("id") Long id, @Param("memberId") Long memberId);

    @Query(
            "select e from WorkoutRecordExercise e left join fetch e.sets where e.record.session.id = :sessionId")
    List<WorkoutRecordExercise> findExercisesWithSets(@Param("sessionId") Long sessionId);

    /** 탈퇴 회원의 기록 세트를 지운다(S15P31E101-284). 기록 종목보다 먼저 지운다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            "delete from WorkoutRecordSet st where st.exercise.id in"
                    + " (select e.id from WorkoutRecordExercise e where e.record.session.memberId = :memberId)")
    int deleteRecordSetsOwnedBy(@Param("memberId") Long memberId);

    /** 탈퇴 회원의 기록 종목을 지운다(S15P31E101-284). 기록보다 먼저 지운다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            "delete from WorkoutRecordExercise e where e.record.id in"
                    + " (select r.id from WorkoutRecord r where r.session.memberId = :memberId)")
    int deleteRecordExercisesOwnedBy(@Param("memberId") Long memberId);

    /** 탈퇴 회원의 기록을 지운다(S15P31E101-284). 세션보다 먼저 지운다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            "delete from WorkoutRecord r where r.session.id in"
                    + " (select s.id from WorkoutSession s where s.memberId = :memberId)")
    int deleteRecordsOwnedBy(@Param("memberId") Long memberId);

    /** 탈퇴 회원의 세션을 삭제 표식이 있는 것까지 모두 지운다(S15P31E101-284). 일정과 기록을 지운 뒤에 부른다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from WorkoutSession s where s.memberId = :memberId")
    int deleteAllOwnedBy(@Param("memberId") Long memberId);
}
