package com.nyamnyam.feature.workout.data.upload

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.generated.model.WorkoutSessionUploadRequest
import com.nyamnyam.core.network.service.WorkoutService
import com.nyamnyam.feature.workout.data.CurrentMemberIdProvider
import com.nyamnyam.feature.workout.data.WorkoutSessionRepository
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import com.nyamnyam.feature.workout.data.toContractString
import com.nyamnyam.feature.workout.data.toRequest
import java.util.UUID
import javax.inject.Inject
import kotlin.random.Random

/** 업로드 한 번 실행의 결과. 워커가 WorkManager 결과로 바꾼다 */
enum class UploadRun {
    /** 보낼 것을 다 보냈거나 보낼 것이 없다(로그아웃 포함) */
    DONE,

    /** 일시 오류로 멈췄다. 규약 7장 간격으로 다시 실행한다 */
    RETRY,

    /** 401·403으로 멈췄다. 다시 로그인하면 이어서 보낸다 */
    STOPPED,
}

/**
 * 현재 회원의 종료한 운동 기록을 시작 시각 순으로 하나씩 서버에 보낸다(REQ-WORKOUT-20, D42-D45, 플랜 S15P31E101-100 2.4·2.6).
 * 워커는 하나만 돌기 때문에(unique work) 실행 시작 때 남은 `UPLOADING` 행은 끊긴 실행의 흔적이고 전송 대기와 똑같이 다시 보낸다.
 * 서버가 같은 `clientUuid`를 200으로 판정하므로 이미 저장된 기록이 두 번 저장되지 않는다.
 * 한 건을 끝낼 때마다 목록을 다시 읽어 실행 중에 종료한 세션도 이어서 보낸다.
 */
class WorkoutSessionUploader
    @Inject
    constructor(
        private val repository: WorkoutSessionRepository,
        private val currentMember: CurrentMemberIdProvider,
        private val service: WorkoutService,
    ) {
        suspend fun uploadPending(): UploadRun {
            val memberId = currentMember.currentMemberId() ?: return UploadRun.DONE
            // 상태 기록이 반영되지 않아도(그 사이 회원이 바뀜) 같은 행을 한 실행에서 두 번 고르지 않는다
            val attempted = mutableSetOf<String>()
            while (true) {
                if (currentMember.currentMemberId() != memberId) return UploadRun.DONE
                // ponytail: 한 건마다 목록 전체를 다시 읽는다. 미전송 기록은 몇 건뿐이라 충분하다
                val session =
                    repository.getUnsentSessions().firstOrNull {
                        it.state != WorkoutSessionState.NEEDS_ATTENTION && it.clientId !in attempted
                    } ?: return UploadRun.DONE
                attempted += session.clientId
                val request =
                    runCatching { session.toUploadRequest() }.getOrElse {
                        // 기기 데이터 문제는 다시 보내도 같다. 한 행 때문에 큐 전체가 매번 멈추지 않게 확인 필요로 둔다
                        repository.setUploadState(session.clientId, WorkoutSessionState.NEEDS_ATTENTION)
                        continue
                    }
                repository.setUploadState(session.clientId, WorkoutSessionState.UPLOADING)
                // 요청 직전에 회원을 다시 확인한다. 목록 조회·상태 기록을 기다리는 사이 계정이 바뀌었으면 보내지 않는다(요구사항 2.9장, 리뷰 A).
                // 행은 전송 중으로 남고 원래 회원이 다시 로그인하면 다시 보낸다. 이미 보낸 요청의 401 재발급 경로는 후속 작업이다
                if (currentMember.currentMemberId() != memberId) return UploadRun.DONE
                val (state, stop, rejectCode) =
                    try {
                        val response = apiCall({ service.uploadSession(request) }) { it.data }
                        repository.recordUploadResult(session.clientId, response.newRecords, response.newBadges)
                        Triple(WorkoutSessionState.SAVED, null, null)
                    } catch (e: ApiException) {
                        e.outcome()
                    }
                repository.setUploadState(session.clientId, state, rejectCode)
                if (stop != null) return stop
            }
        }

        /**
         * 응답별 상태, 멈춤, 거절 코드(플랜 2.4 표, API 규약 7장). 멈추지 않으면 다음 기록으로 간다.
         * 확인 필요일 때만 서버 코드를 남겨 화면이 이유를 보인다(D43, S15P31E101-341)
         */
        private fun ApiException.outcome(): Triple<WorkoutSessionState, UploadRun?, String?> =
            when (status) {
                // 성공 상태인데 저장 응답(data)을 읽지 못하면 같은 UUID로 다시 보내 200으로 확인한다(리뷰 C)
                null, in SUCCESS_STATUSES, in RETRYABLE_STATUSES -> Triple(WorkoutSessionState.PENDING_UPLOAD, UploadRun.RETRY, null)
                UNAUTHORIZED, FORBIDDEN -> Triple(WorkoutSessionState.PENDING_UPLOAD, UploadRun.STOPPED, null)
                else -> Triple(WorkoutSessionState.NEEDS_ATTENTION, null, code.takeIf(REJECT_CODE::matches) ?: ApiException.UNKNOWN)
            }

        private companion object {
            /** 백그라운드 전송이 다시 보내는 상태 코드. 연결 실패와 읽지 못한 응답(상태 없음)도 다시 보낸다 */
            val RETRYABLE_STATUSES = setOf(429, 500, 502, 503, 504)
            val SUCCESS_STATUSES = 200..299
            const val UNAUTHORIZED = 401
            const val FORBIDDEN = 403

            /** 저장하는 거절 코드 형식. 아주 긴 값이 행에 들어가 세션 조회가 실패하지 않게 한다(리뷰 A). 그 밖의 값은 UNKNOWN이다 */
            val REJECT_CODE = Regex("[A-Z0-9_]{1,64}")
        }
    }

/** 보존한 세션을 업로드 계약으로 바꾼다. 구성은 보존 JSON과 같은 계약 DTO라 빠지는 정보가 없다(플랜 S15P31E101-112 결정 2) */
internal fun WorkoutSession.toUploadRequest(): WorkoutSessionUploadRequest =
    WorkoutSessionUploadRequest(
        clientUuid = UUID.fromString(clientId),
        startedAt = startedAt.toContractString(),
        endedAt = checkNotNull(endedAt) { "종료하지 않은 세션은 올리지 않는다" }.toContractString(),
        startExercises = startExercises.map { it.toRequest() },
        performedExercises = performedExercises.map { it.toRequest() },
        routineId = source?.routineId,
        scheduleId = source?.scheduleId,
        scheduledDate = source?.scheduledDate?.toString(),
        routineName = source?.routineName,
    )

/**
 * [failures]번째 실패 뒤의 대기(밀리초). full jitter로 0 이상 `min(30분, 30초 × 2^(failures-1))` 미만에서 고른다(API 규약 7장 백그라운드 전송).
 * `Retry-After`는 이 API가 보내지 않아 더하지 않는다(플랜 2.5)
 */
internal fun uploadRetryDelayMillis(
    failures: Int,
    random: Random = Random.Default,
): Long {
    val ceiling = minOf(RETRY_CAP_MILLIS, RETRY_BASE_MILLIS shl (failures - 1).coerceIn(0, MAX_DOUBLINGS))
    return random.nextLong(ceiling)
}

private const val RETRY_BASE_MILLIS = 30_000L
private const val RETRY_CAP_MILLIS = 30 * 60_000L

/** 30초 × 2^6이 상한 30분을 넘으므로 그 이상은 늘리지 않는다. 큰 횟수에서 넘침을 막는다 */
private const val MAX_DOUBLINGS = 6
