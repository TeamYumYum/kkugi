package com.nyamnyam.feature.workout.ui.routinelist

import com.nyamnyam.feature.workout.data.model.Routine
import com.nyamnyam.feature.workout.data.model.WeeklyGoal
import com.nyamnyam.feature.workout.ui.routineeditor.RoutineDatesState
import java.time.LocalDate

/**
 * [RoutineListScreen]이 그리는 불변 상태. 목록은 폰 사본이며 루틴 ID 오름차순이다
 *
 * @property goal 맨 위 주간 목표 카드(S15P31E101-358). 처음 조회 전에는 [GoalCard.Loading]이라 카드를 그리지 않는다
 * @property goalSheet 목표 선택 바텀시트. null이면 닫혀 있다
 * @property recommendPrompt 처음 목표를 저장한 직후의 "추천받을까요?" 시트. 값은 추천에 쓸 주당 횟수다(S15P31E101-490)
 * @property openRecommend 추천 화면으로 가라는 한 번짜리 이벤트. 값은 주당 횟수다
 * @property today "다음 일정 · 오늘"을 가르는 오늘(한국 날짜)
 * @property upcoming 루틴마다 아직 하지 않은 일정 날짜(오늘 이후, 오름차순). 첫 날짜가 "다음 일정"이고 삭제 확인(W20)은 전부를 적는다
 * @property menuRoutineId ⋯로 연 루틴 메뉴(W19)의 루틴. null이면 닫혀 있다
 * @property deleteRoutineId 삭제를 확인하는 중인 루틴(W20)
 * @property dates 일정에 넣을 날짜를 고르는 시트(W22c)
 * @property scheduledDates 일정을 넣었다는 한 번짜리 알림. 값은 넣은 날짜다
 */
data class RoutineListUiState(
    val routines: List<Routine> = emptyList(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val notice: RoutineListNotice? = null,
    /** 추천에서 가져온 루틴 수. 있으면 RECOMMEND_SAVED 알림을 "루틴 N개를 가져왔어요"로 띄운다 */
    val importedCount: Int? = null,
    val goal: GoalCard = GoalCard.Loading,
    val goalSheet: GoalSheet? = null,
    val recommendPrompt: Int? = null,
    val openRecommend: Int? = null,
    val today: LocalDate? = null,
    val upcoming: Map<Long, List<LocalDate>> = emptyMap(),
    val menuRoutineId: Long? = null,
    val deleteRoutineId: Long? = null,
    val isDeleting: Boolean = false,
    val dates: RoutineDatesState? = null,
    val scheduledDates: List<LocalDate>? = null,
    /** 이 폰에 진행 중인 운동이 있는지. 있으면 내 루틴에서 새 운동을 시작하지 못하게 막는다(S15P31E101-762) */
    val hasActiveSession: Boolean = false,
)

/**
 * CONNECTION은 연결 실패(NETWORK), REFRESH_FAILED는 그 밖의 갱신 실패다. 둘 다 사본은 그대로다(D32). GONE은 편집 중 서버가 없다고 답해 돌아온 경우다(D50).
 * RECOMMEND_SAVED는 추천 루틴을 저장하고 돌아온 경우다. DELETED는 루틴을 지운 뒤, DELETE_CONNECTION·DELETE_FAILED는 지우지 못한 경우다
 */
enum class RoutineListNotice { CONNECTION, REFRESH_FAILED, GONE, RECOMMEND_SAVED, DELETED, DELETE_CONNECTION, DELETE_FAILED }

sealed interface GoalCard {
    data object Loading : GoalCard

    /** 조회 실패. 루틴 사본은 그대로 두고 카드만 다시 시도를 둔다(플랜 결정 9) */
    data object Failed : GoalCard

    data class Loaded(
        val goal: WeeklyGoal,
    ) : GoalCard
}

/**
 * @property isChange 이미 정한 목표를 바꾸는 중. 거짓이면 첫 설정이라 첫 주 안내를 보인다
 * @property selected 고른 횟수. 첫 설정은 고르기 전 null이라 저장이 비활성이다(자동 기본값 없음, 정책 1)
 * @property thisWeekTarget 변경 때 "이번 주는 주 N회 그대로" 안내에 쓴다
 */
data class GoalSheet(
    val isChange: Boolean,
    val selected: Int? = null,
    val thisWeekTarget: Int? = null,
    val isSaving: Boolean = false,
    val error: GoalSaveError? = null,
)

/** CONNECTION 연결 실패, OUT_OF_RANGE 서버가 범위·형식 오류로 거절, FAILED 그 밖(401 포함) */
enum class GoalSaveError { CONNECTION, OUT_OF_RANGE, FAILED }
