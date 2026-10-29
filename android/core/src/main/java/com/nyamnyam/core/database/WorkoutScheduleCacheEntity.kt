package com.nyamnyam.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 서버 운동 일정의 폰 읽기 사본 한 행(REQ-WORKOUT-03·09·20, D03·D04·D07·D32). 명령을 받지 않으며 오프라인 시작 때 일정 출처가 된다.
 * 날짜 범위로 읽으므로 계약 `WorkoutScheduleResponse`의 네 값을 칸으로 나눠 둔다(플랜 S15P31E101-119 결정 1).
 *
 * @property memberId 이 사본을 받은 회원 ID. 모든 조회는 현재 회원과 같은 행만 본다. 로그아웃 뒤 다른 회원에게 보이지 않게 한다(2.9장, 리뷰 A)
 * @property routineId 루틴 ID. 루틴이 삭제된 완료 일정은 null이다. 루틴 이름은 루틴 사본과 이 ID로 결합한다
 * @property scheduledDate 예정일(ISO 날짜). 같은 형식이라 문자열 순서가 날짜 순서다
 * @property completedSessionId 서버에서 연결된 완료 세션 ID. null이면 서버 기준 미완료다
 */
@Entity(tableName = "workout_schedule_cache", indices = [Index("memberId", "scheduledDate")])
data class WorkoutScheduleCacheEntity(
    @PrimaryKey val id: Long,
    val memberId: Long,
    val routineId: Long?,
    val scheduledDate: String,
    val completedSessionId: Long?,
)
