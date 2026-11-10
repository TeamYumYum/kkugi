package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.network.generated.model.NewBadgeResponse
import com.nyamnyam.core.network.generated.model.NewRecordResponse
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import kotlinx.coroutines.flow.Flow
import java.time.Instant

/**
 * 폰에 보존하는 운동 세션(REQ-WORKOUT-20, D36-D43·D50). 모든 읽기·쓰기는 현재 회원의 세션에만 닿는다.
 * 로그아웃 상태(현재 회원 ID 없음)에서는 아무것도 보이지 않고 쓰지도 않는다. 숨긴 세션은 지우지 않는다(요구사항 2.9장).
 * 세트 완료·목표 변경·종목 추가 같은 진행 중 변경은 모델을 바꾼 뒤 [updateActive]로 통째로 저장한다.
 */
interface WorkoutSessionRepository {
    /** 현재 회원의 진행 중 세션. 앱을 다시 열면 이것으로 이어 한다 */
    suspend fun getActiveSession(): WorkoutSession?

    /**
     * 새 세션을 저장한다. 현재 회원에게 진행 중 세션이 이미 있거나 로그아웃 상태면 저장하지 않고 false다.
     * 일정에서 시작한 세션은 그 일정으로 만든 세션이 이미 있어도 false다(D48)
     */
    suspend fun start(session: WorkoutSession): Boolean

    /** 현재 회원이 일정에서 시작한 세션 전부(진행 중·종료). 일정의 진행 중·완료 연결을 계산한다(D48) */
    suspend fun getScheduleSessions(): List<WorkoutSession>

    /** 진행 중 세션의 종료 당시 구성·진행 위치·휴식을 저장한다. 시작 구성·출처·상태는 바꾸지 않는다 */
    suspend fun updateActive(session: WorkoutSession)

    /** 진행 중 세션을 종료해 전송 대기로 둔다. 종료 시각 검증은 호출하는 쪽이 한다(REQ-WORKOUT-17) */
    suspend fun finish(
        clientId: String,
        endedAt: Instant,
    )

    /** 진행 중 세션을 버린다(D41). 종료한 기록은 지우지 않는다 */
    suspend fun cancel(clientId: String)

    /**
     * 현재 회원의 세션 하나를 관찰한다(-102 완료 화면). 전송 상태가 바뀔 때마다 다시 낸다.
     * 없거나 다른 회원의 세션이거나 로그아웃 상태면 null이다. 구독을 시작할 때의 회원으로 거른다
     */
    fun observeSession(clientId: String): Flow<WorkoutSession?>

    /** 종료했지만 서버 저장 완료가 아닌 기록. 시작 시각 순이다(-100) */
    suspend fun getUnsentSessions(): List<WorkoutSession>

    /**
     * 종료한 기록의 전송 상태를 바꾼다(-100). 진행 중 세션과 [WorkoutSessionState.IN_PROGRESS]는 받지 않는다.
     * [rejectCode]는 확인 필요의 서버 오류 코드다(-341). 다른 상태로 바꾸면 null로 지워진다
     */
    suspend fun setUploadState(
        clientId: String,
        state: WorkoutSessionState,
        rejectCode: String? = null,
    )

    /** 현재 회원의 업로드 성공 결과를 남긴다. 이미 남긴 결과는 덮지 않는다. */
    suspend fun recordUploadResult(
        clientId: String,
        newRecords: List<NewRecordResponse>,
        newBadges: List<NewBadgeResponse>,
    )

    /**
     * 종목마다 그 종목을 마지막으로 수행한 종료 세션의 종목(D30, S15P31E101-326). 이 폰의 현재 회원 기록과 서버 완료 기록을 합쳐 본다(-379).
     * 완료 세트가 없는 종목은 수행으로 보지 않는다. 결과에 없는 종목은 이력이 없다(첫 기록).
     * 조회 중 현재 회원이 바뀌면 [MemberChangedException]을 던진다. 호출자는 결과 없이 조회 실패로 다룬다
     */
    suspend fun getLastPerformed(exerciseIds: Set<Long>): LastPerformed
}

/** 이전 기록 조회 결과. [serverChecked]가 거짓이면 서버를 못 읽어 이 폰 기록만 썼다(D30 오프라인 한계, S15P31E101-379 결정 8) */
data class LastPerformed(
    val exercises: Map<Long, SessionExercise>,
    val serverChecked: Boolean,
)

/** 이전 기록 조회 중 현재 회원이 바뀌었다. 이전 회원의 결과를 쓰지 않도록 버린다(S15P31E101-379 리뷰 F1) */
class MemberChangedException : IllegalStateException("조회 중 현재 회원이 바뀌었다")

/**
 * 현재 로그인한 회원 ID. 로그인 응답의 `memberId`이며 로그아웃 상태면 null이다(요구사항 2.9장).
 * `WorkoutRepositoryModule`이 `:core/auth`의 `CurrentMemberProvider`(S15P31E101-250)에 위임한다. 저장소를 읽지 못하면 예외를 그대로 던진다
 */
fun interface CurrentMemberIdProvider {
    suspend fun currentMemberId(): Long?
}
