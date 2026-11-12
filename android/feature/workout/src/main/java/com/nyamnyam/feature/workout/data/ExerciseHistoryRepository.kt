package com.nyamnyam.feature.workout.data

import com.nyamnyam.feature.workout.data.model.ExerciseHistory

/**
 * 운동별 기록(W53-W57)을 셀 끝낸 기록을 읽는다. 서버에 종목별 집계 API가 없어(REQ-WORKOUT-29) 이 폰의 현재 회원 기록과
 * 최근 1년(목록 API 기간 상한)의 서버 기록 상세를 합친다. 조회만 한다
 */
fun interface ExerciseHistoryRepository {
    suspend fun getHistory(): ExerciseHistory
}
