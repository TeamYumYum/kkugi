package com.nyamnyam.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * 운동 세션 DAO. feature의 Repository 구현만 받는다(규칙 viewmodel-repository-only·feature-no-room).
 * 모든 쿼리가 소유 회원 ID를 받는다. 다른 회원의 행은 읽지도 바꾸지도 않는다(요구사항 2.9장).
 */
@Dao
interface WorkoutSessionDao {
    @Query("SELECT * FROM workout_session WHERE memberId = :memberId AND state = 'IN_PROGRESS'")
    suspend fun getInProgress(memberId: Long): WorkoutSessionEntity?

    @Query("SELECT * FROM workout_session WHERE memberId = :memberId AND clientId = :clientId")
    suspend fun get(
        memberId: Long,
        clientId: String,
    ): WorkoutSessionEntity?

    /** [get]과 같은 행을 관찰한다. 업로드가 상태를 바꿀 때마다 다시 낸다(완료 화면, S15P31E101-102) */
    @Query("SELECT * FROM workout_session WHERE memberId = :memberId AND clientId = :clientId")
    fun observe(
        memberId: Long,
        clientId: String,
    ): Flow<WorkoutSessionEntity?>

    /** 그 회원의 진행 중 세션이 없을 때만 넣는다. 회원당 진행 중 하나다(REQ-WORKOUT-09, 플랜 Q2). 넣었으면 true */
    @Transaction
    suspend fun insertIfNoneInProgress(session: WorkoutSessionEntity): Boolean {
        if (getInProgress(session.memberId) != null) return false
        insert(session)
        return true
    }

    @Insert
    suspend fun insert(session: WorkoutSessionEntity)

    /**
     * 진행 중 세션의 종료 당시 구성·진행 위치·휴식만 바꾼다. 시작 구성과 출처는 바꾸지 않는다(D50).
     * 상태 조건을 같은 문장에 두어 종료·취소와 겹쳐도 끝난 세션을 되살리지 않는다. 바뀐 행 수를 돌려준다
     */
    @Query(
        "UPDATE workout_session SET performedExercises = :performedExercises, " +
            "currentExerciseOrder = :currentExerciseOrder, currentSetNo = :currentSetNo, " +
            "restEndsAtEpochMillis = :restEndsAtEpochMillis, restExerciseOrder = :restExerciseOrder, restSetNo = :restSetNo " +
            "WHERE memberId = :memberId AND clientId = :clientId AND state = 'IN_PROGRESS'",
    )
    suspend fun updateProgress(
        memberId: Long,
        clientId: String,
        performedExercises: String,
        currentExerciseOrder: Int?,
        currentSetNo: Int?,
        restEndsAtEpochMillis: Long?,
        restExerciseOrder: Int?,
        restSetNo: Int?,
    ): Int

    /** 진행 중 세션을 종료해 전송 대기로 둔다. 휴식은 함께 끝낸다. 바뀐 행 수를 돌려준다 */
    @Query(
        "UPDATE workout_session SET state = 'PENDING_UPLOAD', endedAt = :endedAt, " +
            "restEndsAtEpochMillis = NULL, restExerciseOrder = NULL, restSetNo = NULL " +
            "WHERE memberId = :memberId AND clientId = :clientId AND state = 'IN_PROGRESS'",
    )
    suspend fun finish(
        memberId: Long,
        clientId: String,
        endedAt: String,
    ): Int

    /** 종료했지만 서버 저장 완료가 아닌 기록. 시작 시각 순이다 */
    @Query(
        "SELECT * FROM workout_session WHERE memberId = :memberId " +
            "AND state IN ('PENDING_UPLOAD', 'UPLOADING', 'NEEDS_ATTENTION') ORDER BY startedAt",
    )
    suspend fun getUnsent(memberId: Long): List<WorkoutSessionEntity>

    /**
     * 종료 날짜가 [from]-[to](ISO 날짜, 양 끝 포함) 안인 종료 기록(S15P31E101-117). 진행 중 세션은 빼고 전송 상태는 가리지 않는다.
     * 종료 시각이 `+09:00` 문자열이라 앞 10자리가 서버 기간 조회와 같은 한국 날짜다
     */
    @Query(
        "SELECT * FROM workout_session WHERE memberId = :memberId AND state != 'IN_PROGRESS' " +
            "AND substr(endedAt, 1, 10) BETWEEN :from AND :to",
    )
    suspend fun getFinishedBetween(
        memberId: Long,
        from: String,
        to: String,
    ): List<WorkoutSessionEntity>

    /** 로그아웃 안내의 미전송 건수(Member). 진행 중 세션과 서버 저장 완료가 아닌 종료 기록을 센다(플랜 Q3) */
    @Query("SELECT COUNT(*) FROM workout_session WHERE memberId = :memberId AND state != 'SAVED'")
    suspend fun countUnsent(memberId: Long): Int

    /** 전송 상태와 거절 코드를 함께 바꾼다. 확인 필요가 아니면 [rejectCode]는 null이라 이전 코드가 지워진다(S15P31E101-341) */
    @Query(
        "UPDATE workout_session SET state = :state, rejectCode = :rejectCode " +
            "WHERE memberId = :memberId AND clientId = :clientId AND state != 'IN_PROGRESS'",
    )
    suspend fun updateUploadState(
        memberId: Long,
        clientId: String,
        state: String,
        rejectCode: String?,
    )

    /** 현재 회원의 업로드 결과를 한 번만 남긴다. 재전송 응답이 처음 받은 결과를 덮지 않는다. */
    @Query(
        "UPDATE workout_session SET newRecords = :newRecords, newBadges = :newBadges " +
            "WHERE memberId = :memberId AND clientId = :clientId AND newBadges IS NULL",
    )
    suspend fun recordUploadResult(
        memberId: Long,
        clientId: String,
        newRecords: String,
        newBadges: String,
    )

    /** 진행 중 세션만 지운다(D41). 종료한 기록은 지우지 않는다(D46) */
    @Query("DELETE FROM workout_session WHERE memberId = :memberId AND clientId = :clientId AND state = 'IN_PROGRESS'")
    suspend fun deleteInProgress(
        memberId: Long,
        clientId: String,
    )

    /**
     * 그 회원의 세션을 상태와 관계없이 모두 지운다. 회원 탈퇴 때만 쓴다(S15P31E101-286 설계 결정 6). 회원이 고르는 기록 삭제가 아니므로
     * 종료 기록 삭제 금지(D46)의 예외다. 다른 회원의 행은 지우지 않는다
     */
    @Query("DELETE FROM workout_session WHERE memberId = :memberId")
    suspend fun deleteAllOfMember(memberId: Long)

    /** 종료한 기록 전부(전송 상태 무관). 시작 시각 최신순이다. 이전 기록 표시(D30, S15P31E101-326)가 쓴다 */
    @Query("SELECT * FROM workout_session WHERE memberId = :memberId AND state != 'IN_PROGRESS' ORDER BY startedAt DESC")
    suspend fun getEnded(memberId: Long): List<WorkoutSessionEntity>

    /** 그 회원이 일정에서 시작한 세션 전부. 상태와 관계없다. 일정 화면이 진행 중·완료 연결을 계산한다(D48, 플랜 S15P31E101-119 결정 6) */
    @Query("SELECT * FROM workout_session WHERE memberId = :memberId AND scheduleId IS NOT NULL")
    suspend fun getScheduleSessions(memberId: Long): List<WorkoutSessionEntity>

    @Query("SELECT COUNT(*) FROM workout_session WHERE memberId = :memberId AND scheduleId = :scheduleId")
    suspend fun countOfSchedule(
        memberId: Long,
        scheduleId: Long,
    ): Int

    /**
     * 진행 중 세션이 없고 그 일정으로 만든 세션 행도 없을 때만 넣는다. 일정 하나에 완료 기록 하나다(D48).
     * 취소한 세션은 행을 지우므로 다시 시작할 수 있다. 넣었으면 true
     */
    @Transaction
    suspend fun insertIfScheduleFree(session: WorkoutSessionEntity): Boolean {
        val scheduleId = requireNotNull(session.scheduleId) { "일정에서 시작한 세션만 받는다" }
        if (getInProgress(session.memberId) != null || countOfSchedule(session.memberId, scheduleId) > 0) return false
        insert(session)
        return true
    }
}
