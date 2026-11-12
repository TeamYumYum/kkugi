package com.nyamnyam.feature.workout.ui.workouthome

import com.nyamnyam.feature.workout.data.model.WeeklyGoal
import com.nyamnyam.feature.workout.ui.routinelist.GoalSaveError
import com.nyamnyam.feature.workout.ui.routinelist.GoalSheet
import java.time.LocalDate

/**
 * [WorkoutHomeScreen]이 그리는 불변 상태(시안 G W1 운동 탭, W14 루틴이 없는 처음).
 *
 * @property isLoading 루틴·일정 사본을 아직 한 번도 읽지 못했다
 * @property loadFailed 사본을 한 번도 읽지 못하고 읽기가 실패했다. 다시 시도를 보인다
 * @property isOffline 마지막 목표·스트릭 조회가 연결 실패였다. 운동은 오프라인에서도 기록되므로 배너만 띄운다
 * @property goal 서버 목표. 조회에 실패하면 마지막으로 받은 값이고, 그것도 없으면 null이다
 * @property streakWeeks 운동 스트릭 주 수. 0이거나 모르면 null이라 알약을 숨긴다
 * @property routineCount 루틴 사본의 개수. "02 이번 주" 오른쪽 "루틴 N개"에 쓴다
 * @property isFirstRun 루틴이 없고 진행 중 세션도 없다. W14를 그린다
 * @property goalNeeded 추천을 누를 때 목표가 없어 이동하지 않았다. 칩을 먼저 고르라고 안내한다
 * @property openRecommend 추천 화면으로 가라는 한 번짜리 이벤트. 값은 주당 횟수다
 * @property goalSheet "다른 횟수"로 연 1~7회 목표 시트. null이면 닫혀 있다(리뷰 F1)
 * @property recommendSaved 추천 화면에서 루틴을 저장하고 돌아왔다. 다음 화면 표시까지 안내를 띄운다(리뷰 F6)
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
    val routineCount: Int = 0,
    val isFirstRun: Boolean = false,
    val goalSaving: Boolean = false,
    val goalError: GoalSaveError? = null,
    val goalNeeded: Boolean = false,
    val openRecommend: Int? = null,
    val goalSheet: GoalSheet? = null,
    val recommendSaved: Boolean = false,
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
    /** 오늘 예정한 일정이 없다. 자유 운동을 시작한다 */
    data object Free : TodayTile

    /**
     * 진행 중 세션. 이어 하기·끝내기·취소를 고른다(S15P31E101-365).
     *
     * @property routineName 자유 운동이면 null
     */
    data class Active(
        val clientId: String,
        val routineName: String?,
        val doneExercises: Int,
        val totalExercises: Int,
    ) : TodayTile

    /** 오늘 예정한 루틴 일정. "시작하기"로 일정을 시작한다 */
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
 */
data class WeekTile(
    val scheduleId: Long,
    val date: LocalDate,
    val name: String?,
    val totalExercises: Int,
    val doneExercises: Int,
)
