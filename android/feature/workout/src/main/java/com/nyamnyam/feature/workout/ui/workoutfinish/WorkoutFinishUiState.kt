package com.nyamnyam.feature.workout.ui.workoutfinish

import com.nyamnyam.core.network.generated.model.NewBadgeResponse
import com.nyamnyam.core.network.generated.model.NewRecordResponse
import com.nyamnyam.feature.workout.data.model.WeeklyGoal
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

/**
 * [WorkoutFinishScreen]이 그리는 불변 상태. 로딩이 끝났는데 [result]가 null이면 세션을 찾을 수 없다(플랜 결정 8).
 */
data class WorkoutFinishUiState(
    val isLoading: Boolean = true,
    val result: FinishResult? = null,
    val streak: FinishStreak? = null,
    val routineApply: RoutineApply = RoutineApply(),
    val weeks: List<FinishWeek>? = null,
)

/**
 * 완료 화면의 주 표시 하나(시안 W8, 플랜 S15P31E101-644 결정 2). 판정 이력의 마지막 5주이고 마지막이 이번 주다.
 * 이력을 받지 못했으면 [WorkoutFinishUiState.weeks]가 null이고 줄을 그리지 않는다
 */
data class FinishWeek(
    val weekStartDate: LocalDate,
    val state: FinishWeekState,
)

/** DONE 판정이 달성인 지난 주, MISSED 판정이 미달성인 지난 주, NONE 판정이 없는 지난 주(빈 원), CURRENT 이번 주 */
enum class FinishWeekState { DONE, MISSED, NONE, CURRENT }

/**
 * "루틴에 반영하기"(D51, S15P31E101-491 결정 7-10, 화면 설계 2 W8′·W40-W42). [visible]은 루틴으로 시작했고 완료 세트가 있을 때다.
 * [enabled]는 반영 중·확인 창·성공 뒤·막힘에 거짓이다. [confirming]이면 시작 뒤 바뀐 루틴을 덮어쓸지 묻는다(W41).
 *
 * @property routineName 줄과 시트 문구의 루틴 이름
 * @property blocked 누를 수 없는 이유. 줄을 회색으로 막고 이유를 줄 안에 적는다(W8′-2·W42)
 * @property confirmChanges 덮어쓰기 확인 창에 적을 바뀌는 목표
 * @property applied 반영한 결과. 시트(W40)가 열려 있는 동안만 있다
 */
data class RoutineApply(
    val visible: Boolean = false,
    val enabled: Boolean = false,
    val confirming: Boolean = false,
    val notice: RoutineApplyNotice? = null,
    val routineName: String = "",
    val blocked: RoutineApplyBlock? = null,
    val confirmChanges: List<RoutineChange> = emptyList(),
    val applied: RoutineApplyPlan? = null,
)

/** OFFLINE 연결이 없어 반영할 수 없음(D51), DELETED 운동하는 동안 루틴이 삭제됨(D50) */
enum class RoutineApplyBlock { OFFLINE, DELETED }

/**
 * APPLIED 반영함, SAME 이미 루틴과 같음, NO_MATCH 대응 종목 없음, GONE 루틴이 삭제됨(D50),
 * CONNECTION 연결 실패(D09), FAILED 그 밖의 실패
 */
enum class RoutineApplyNotice { APPLIED, SAME, NO_MATCH, GONE, CONNECTION, FAILED }

/**
 * 완료 화면의 운동 스트릭(Q-WORKOUT-19, S15P31E101-358). 숫자는 마지막으로 받은 서버 값이며 폰에서 늘리지 않는다.
 *
 * @property weeks `growth/me`의 `currentWeeks`. 앱이 뜬 뒤 한 번도 받지 못했으면 null
 * @property goal 이번 주 목표와 진행. 받지 못했으면 null
 * @property checkedAt [weeks]를 서버에서 받은 시각. 모르면 null이다(S15P31E101-668)
 */
data class FinishStreak(
    val weeks: Int?,
    val goal: WeeklyGoal?,
    val status: StreakStatus,
    val checkedAt: Instant? = null,
)

/** WAITING 기록이 서버에 아직 없다(전송 대기·전송 중·재조회 실패), REFLECTING 달성했지만 스트릭에 아직 반영되지 않았다, SHOWN 확인한 서버 값 */
enum class StreakStatus { WAITING, REFLECTING, SHOWN }

/**
 * 끝낸 운동 하나의 결과. 운동 시간과 세트는 종료 뒤 바뀌지 않는다(D42·D43).
 * 전송 뒤에는 [uploadState], [newBadges], [newRecords]가 갱신된다.
 *
 * @property routineName 루틴에서 시작했으면 그 이름, 자유 운동이면 null
 * @property elapsed 종료 시각 - 시작 시각. 휴식과 백그라운드를 포함한다(D23)
 * @property exercises 완료 세트가 하나 이상인 종목만, 종료 당시 순서대로(플랜 결정 3)
 * @property rejectCode 확인 필요의 서버 오류 코드(D43, S15P31E101-341). 모르면 null
 * @property clientId 배지 소비 순번을 보존할 때 쓰는 세션 식별자다.
 * @property newBadges 업로드 성공으로 받은 새 배지다. 결과를 아직 받지 않았으면 빈 목록이다.
 * @property newRecords 업로드 성공으로 받은 새 기록이다. 결과를 아직 받지 않았으면 빈 목록이다.
 * @property totalSets 건너뛴 세트와 종목을 포함한 전체 세트 수. "완료 세트 13 / 17"의 분모다(W8′-1)
 */
data class FinishResult(
    val routineName: String?,
    val routineId: Long? = null,
    val startedAt: Instant,
    val endedAt: Instant,
    val elapsed: Duration,
    val exercises: List<FinishedExercise>,
    val uploadState: WorkoutSessionState,
    val rejectCode: String? = null,
    val totalVolumeKg: Long = 0,
    val clientId: String = "",
    val newBadges: List<NewBadgeResponse> = emptyList(),
    val newRecords: List<NewRecordResponse> = emptyList(),
    val totalSets: Int = 0,
) {
    val completedSets: Int get() = exercises.sumOf { it.completedSets }
}

data class FinishedExercise(
    val name: String,
    val completedSets: Int,
)
