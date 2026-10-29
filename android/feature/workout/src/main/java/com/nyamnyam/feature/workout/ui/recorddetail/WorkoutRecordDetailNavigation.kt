package com.nyamnyam.feature.workout.ui.recorddetail

/**
 * 운동 기록 상세 화면 경로. :app이 등록한다(ADR-05). 세션 ID로 폰 사본을 먼저 찾고, 없으면 서버 ID로 서버 상세를 읽는다(플랜 S15P31E101-117 결정 7).
 * 폰에만 있는 기록은 서버 ID가 [NO_SERVER_ID]다
 */
object WorkoutRecordDetailNavigation {
    const val ARG_CLIENT_ID = "clientId"
    const val ARG_SERVER_ID = "serverId"
    const val NO_SERVER_ID = -1L
    const val ROUTE = "workout-record/{$ARG_CLIENT_ID}?$ARG_SERVER_ID={$ARG_SERVER_ID}"

    fun route(
        clientId: String,
        serverId: Long?,
    ) = "workout-record/$clientId?$ARG_SERVER_ID=${serverId ?: NO_SERVER_ID}"
}
