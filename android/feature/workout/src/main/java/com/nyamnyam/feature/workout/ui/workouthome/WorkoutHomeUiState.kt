package com.nyamnyam.feature.workout.ui.workouthome

import com.nyamnyam.feature.workout.data.model.WeeklyGoal
import com.nyamnyam.feature.workout.ui.routinelist.GoalSaveError
import com.nyamnyam.feature.workout.ui.routinelist.GoalSheet
import com.nyamnyam.feature.workout.ui.workoutstart.PendingStart
import com.nyamnyam.feature.workout.ui.workoutstart.RoutineChoice
import java.time.Instant
import java.time.LocalDate

/**
 * [WorkoutHomeScreen]이 그리는 불변 상태(시안 G W1 운동 탭, W1′-1·W1′-2, W14 루틴이 없는 처음).
 *
 * @property isLoading 루틴·일정 사본을 아직 한 번도 읽지 못했다
 * @property loadFailed 사본을 한 번도 읽지 못하고 읽기가 실패했다. 다시 시도를 보인다
 * @property isOffline 마지막 목표·스트릭 조회가 연결 실패였다. 운동은 오프라인에서도 기록되므로 배너만 띄운다
 * @property goal 서버 목표. 조회에 실패하면 마지막으로 받은 값이고, 그것도 없으면 null이다
 * @property streakWeeks 운동 스트릭 주 수. 0이거나 모르면 null이라 알약을 숨긴다
 * @property isFirstRun 루틴이 없고 진행 중 세션도 없다. W14를 그린다
 * @property goalNeeded 추천을 누를 때 목표가 없어 이동하지 않았다. 칩을 먼저 고르라고 안내한다
 * @property openRecommend 추천 화면으로 가라는 한 번짜리 이벤트. 값은 주당 횟수다
 * @property goalSheet "다른 횟수"로 연 1~7회 목표 시트. null이면 닫혀 있다(리뷰 F1)
 * @property recommendSaved 추천 화면에서 루틴을 저장하고 돌아왔다. 다음 화면 표시까지 안내를 띄운다(리뷰 F6)
 * @property date 오늘(한국 날짜). "01 오늘 · 10월 28일 수요일"과 다음 일정 날짜를 적는다
 * @property routines 저장한 루틴. 다음 일정의 루틴이 맨 앞이다. "오늘" 카드에 모두 "시작"을 둔다
 * @property nextSchedule 오늘 뒤의 가장 이른 예정 일정. W1′-1 안내 "다음 일정은 30일(금) 풀 데이예요."에 쓴다
 * @property weekRoutineCount "02 이번 주" 오른쪽 "루틴 N개". 오늘부터 이번 주 일요일까지 끝내지 않은 일정 수다
 * @property unfinished 오래 둔 진행 중 운동(W29). 앱을 다시 열어 운동 탭이 보일 때 한 번 띄운다
 * @property startPending W27에서 고른 새 운동을 열라는 한 번짜리 이벤트. 진행 중 운동이 끝났거나 버려졌을 때만 생긴다
 */
data class WorkoutHomeUiState(
    val isLoading: Boolean = true,
    val loadFailed: Boolean = false,
    val isOffline: Boolean = false,
    val goal: WeeklyGoal? = null,
    val weekly: WeeklyCard = WeeklyCard.Unknown,
    val streakWeeks: Int? = null,
    val today: TodayTile = TodayTile.Free,
    val weekTiles: List<WeekTile> = emptyList(),
    val isFirstRun: Boolean = false,
    val goalSaving: Boolean = false,
    val goalError: GoalSaveError? = null,
    val goalNeeded: Boolean = false,
    val openRecommend: Int? = null,
    val goalSheet: GoalSheet? = null,
    val recommendSaved: Boolean = false,
    /** 추천에서 가져온 루틴 수. 있으면 안내를 "루틴 N개를 가져왔어요"로 적는다 */
    val recommendImported: Int? = null,
    val date: LocalDate? = null,
    val routines: List<RoutineChoice> = emptyList(),
    val nextSchedule: NextSchedule? = null,
    val weekRoutineCount: Int = 0,
    val unfinished: UnfinishedWorkout? = null,
    val startPending: PendingStart? = null,
)

/** 오늘 뒤의 첫 예정 일정 */
data class NextSchedule(
    val date: LocalDate,
    val routineName: String,
)

/**
 * W29 "끝내지 않은 운동이 있어요". 마지막 세트(없으면 시작)에서 [UNFINISHED_AFTER]가 지난 진행 중 운동이다.
 *
 * @property lastSetAt 마지막으로 완료한 세트의 시각. 완료한 세트가 없으면 null이다
 */
data class UnfinishedWorkout(
    val clientId: String,
    val routineName: String?,
    val startedAt: Instant,
    val lastSetAt: Instant?,
    val completedSets: Int,
)

/** 맨 위 카드. [Unset]이면 "주 몇 번 운동할까요?" 칩 카드를 그린다 */
sealed interface WeeklyCard {
    /** 목표를 받지 못했고 마지막 값도 없다 */
    data object Unknown : WeeklyCard

    data object Unset : WeeklyCard

    /** @property count 이번 주에 센 횟수. 서버가 세지 못하면 null이다 */
    data class Progress(
        val count: Int?,
        val target: Int,
    ) : WeeklyCard
}

/** "01 오늘"의 하늘색 모눈 타일 */
sealed interface TodayTile {
    /** 오늘 예정한 일정이 없다. "오늘" 카드에 루틴마다 "시작"을 둔다(W1′-1) */
    data object Free : TodayTile

    /**
     * 진행 중 세션(시안 W1′-2). "돌아가기" 하나만 둔다. 끝내기와 운동 취소는 운동 화면 안에 있다.
     *
     * @property routineName 자유 운동이면 null
     * @property startedAt 시작 시각. "오후 7:02 시작"과 "운동 N분째"를 계산한다
     * @property completedSets 완료한 세트 수. 건너뛴 세트는 세지 않는다
     * @property routineId 출처 루틴. 자유 운동이면 null이다. 같은 운동을 다시 누르면 W27 없이 돌아가는 데 쓴다(D48)
     * @property scheduleId 출처 일정. 일정 없이 시작했으면 null이다
     */
    data class Active(
        val clientId: String,
        val routineName: String?,
        val doneExercises: Int,
        val totalExercises: Int,
        val startedAt: Instant,
        val completedSets: Int,
        val routineId: Long? = null,
        val scheduleId: Long? = null,
    ) : TodayTile

    /** 오늘 예정한 루틴 일정. "오늘" 카드 맨 위 "오늘 일정" 줄의 "시작"으로 일정을 시작한다(W1′-3) */
    data class Scheduled(
        val scheduleId: Long,
        val routineId: Long,
        val name: String,
        val totalExercises: Int,
        val estimatedMinutes: Int,
    ) : TodayTile

    /** 오늘 일정을 끝냈다. @property name 루틴이 지워졌으면 null이다 */
    data class Done(
        val name: String?,
        val totalExercises: Int,
    ) : TodayTile
}

/**
 * "02 이번 주"의 일정 타일 하나.
 *
 * @property name 루틴이 지워졌거나 사본에 없으면 null이다
 * @property doneExercises 끝낸 일정은 [totalExercises], 진행 중이면 끝낸 종목 수, 그 밖은 0이다
 * @property completed 끝낸 일정이다. 운동 탭은 끝낸 일정과 지난 날짜를 빼고 보인다(시안 W1′-2)
 */
data class WeekTile(
    val scheduleId: Long,
    val date: LocalDate,
    val name: String?,
    val totalExercises: Int,
    val doneExercises: Int,
    val completed: Boolean = false,
)
