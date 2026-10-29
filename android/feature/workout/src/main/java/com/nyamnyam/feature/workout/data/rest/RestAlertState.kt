package com.nyamnyam.feature.workout.data.rest

import androidx.annotation.VisibleForTesting

/**
 * 휴식 끝 알림의 프로세스 안 공유 상태(S15P31E101-327 리뷰 B·E). 예약 변경, 알림 게시, 화면 햅틱이 모두 이 잠금 하나를 지난다.
 * 그래서 Room을 읽은 뒤 게시하기 전에 취소·화면 복귀가 끼어들면 게시하지 않고, 한 휴식(종료 시각)은 알림과 화면 햅틱 중 먼저 차지한 한 경로로만 알린다.
 * 프로세스가 새로 뜨면 예약을 모르는 상태다. 그때는 알람이 남긴 종료 시각과 Room 대조만으로 게시한다(결정 9).
 */
object RestAlertState {
    private val lock = Any()
    private var scheduled: Long? = null
    private var scheduleKnown = false
    private var alerted: Long? = null
    private var screenVisible = false

    /** 운동 화면이 RESUMED인 동안 true다. 화면이 켜고 끈다 */
    var sessionScreenVisible: Boolean
        get() = synchronized(lock) { screenVisible }
        set(value) = synchronized(lock) { screenVisible = value }

    /** 예약을 [endsAtMillis]로 바꾸고, 같은 잠금 안에서 [apply]로 시스템 알람을 맞춘다. null은 취소다 */
    fun schedule(
        endsAtMillis: Long?,
        apply: (Long?) -> Unit,
    ) = synchronized(lock) {
        scheduled = endsAtMillis
        scheduleKnown = true
        apply(endsAtMillis)
    }

    /** 이 프로세스가 아는 예약이 있으면 [apply]로 다시 건다(리뷰 C, 정확한 알람 권한이 바뀐 뒤) */
    fun rearm(apply: (Long) -> Unit) {
        synchronized(lock) { scheduled?.let(apply) }
    }

    /** 알림 경로가 [endsAtMillis] 휴식을 차지한다. 화면이 보이거나, 예약이 바뀌었거나, 이미 알렸으면 false이고 [post]를 부르지 않는다 */
    fun claimForNotification(
        endsAtMillis: Long,
        post: () -> Unit,
    ): Boolean =
        synchronized(lock) {
            if (screenVisible || alerted == endsAtMillis || (scheduleKnown && scheduled != endsAtMillis)) return false
            alerted = endsAtMillis
            post()
            true
        }

    /** 화면 햅틱 경로가 [endsAtMillis] 휴식을 차지한다. 알림이 이미 알렸으면 false다 */
    fun claimForScreen(endsAtMillis: Long): Boolean =
        synchronized(lock) {
            if (alerted == endsAtMillis) return false
            alerted = endsAtMillis
            true
        }

    @VisibleForTesting
    fun reset() =
        synchronized(lock) {
            scheduled = null
            scheduleKnown = false
            alerted = null
            screenVisible = false
        }
}
