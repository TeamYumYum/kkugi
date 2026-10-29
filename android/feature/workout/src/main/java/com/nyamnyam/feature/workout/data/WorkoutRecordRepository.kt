package com.nyamnyam.feature.workout.data

import com.nyamnyam.feature.workout.data.model.WorkoutRecordDetail
import com.nyamnyam.feature.workout.data.model.WorkoutRecordList
import java.time.YearMonth

/**
 * 끝낸 운동 기록 조회(REQ-WORKOUT-28, 플랜 S15P31E101-117). 폰의 현재 회원 기록과 서버 기록을 합친다. 조회만 한다(REQ-WORKOUT-30, D46).
 * 서버 실패는 예외가 아니라 결과로 알린다. 폰 기록을 가리지 않기 위해서다
 */
interface WorkoutRecordRepository {
    /** 종료 시각의 한국 날짜가 [month] 안인 기록. 종료 시각 내림차순이다 */
    suspend fun getRecords(month: YearMonth): WorkoutRecordList

    /** 폰 사본이 있으면 그것을, 없으면 [serverId]로 서버 상세를 읽는다. [serverId]가 있으면 폰 사본도 서버 저장 완료로 돌려준다 */
    suspend fun getRecord(
        clientId: String,
        serverId: Long?,
    ): WorkoutRecordDetail
}
