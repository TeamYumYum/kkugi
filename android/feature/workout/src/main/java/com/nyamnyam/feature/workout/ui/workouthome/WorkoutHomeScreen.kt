package com.nyamnyam.feature.workout.ui.workouthome

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GCssShadow
import com.nyamnyam.designsystem.g.GErrorState
import com.nyamnyam.designsystem.g.GFlame
import com.nyamnyam.designsystem.g.GGridBackground
import com.nyamnyam.designsystem.g.GHalfGauge
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GLoadingState
import com.nyamnyam.designsystem.g.GOfflineBanner
import com.nyamnyam.designsystem.g.GProgressCells
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.gCssShadow
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.WeeklyGoal
import com.nyamnyam.feature.workout.ui.routinelist.GoalSaveError
import com.nyamnyam.feature.workout.ui.routinelist.WeeklyGoalSheet
import com.nyamnyam.feature.workout.ui.routinerecommend.recommendImportedMessage
import com.nyamnyam.feature.workout.ui.workoutstart.RoutineRow
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * 운동 탭의 콜백 묶음. 화면은 상태와 이 콜백만 받는다(규칙 screen-no-viewmodel-param).
 *
 * @property onOpenSchedule 오른쪽 위 달력 단추와 이번 주 일정 타일. 한 달 일정 화면(W22b)을 연다
 * @property onOpenStart 오늘 일정이 있는 날의 "다른 운동으로 시작". 루틴이나 빈 운동을 고르는 운동 시작 화면을 연다
 * @property onStartRoutine 일정이 없는 날(W1′-1) 루틴 줄의 "시작". 그 루틴으로 바로 시작한다
 * @property onStartFree "빈 운동으로 시작"(W26)
 * @property onResumeSession 진행 중 카드의 "돌아가기"와 W29 "이어 하기"
 * @property onFinishSession W29 "끝내고 저장하기". 진행 중 세션을 끝내기 전 확인(W31)으로 연다
 * @property onCancelSession W29 "기록 버리기". 진행 중 세션을 운동 취소 확인(W28)으로 연다
 */
data class WorkoutHomeActions(
    val onOpenSchedule: () -> Unit = {},
    val onOpenRoutines: () -> Unit = {},
    val onOpenRoutine: (Long) -> Unit = {},
    val onCreateRoutine: () -> Unit = {},
    val onStartSchedule: (Long) -> Unit = {},
    val onStartRoutine: (Long) -> Unit = {},
    val onStartFree: () -> Unit = {},
    val onOpenStart: () -> Unit = {},
    val onResumeSession: () -> Unit = {},
    val onFinishSession: (clientId: String) -> Unit = {},
    val onCancelSession: (clientId: String) -> Unit = {},
    val onRecommend: () -> Unit = {},
    val onGoalSelected: (Int) -> Unit = {},
    val onOpenGoalSheet: () -> Unit = {},
    val onGoalSheetSelected: (Int) -> Unit = {},
    val onGoalSheetSave: () -> Unit = {},
    val onGoalSheetDismissed: () -> Unit = {},
    val onUnfinishedDismissed: () -> Unit = {},
    val onRetry: () -> Unit = {},
)

/**
 * 운동 탭(시안 W1′-1 일정이 없는 날, W1′-2 진행 중, W14 루틴이 없는 처음, W17 목표 시트, W29 끝내지 않은 운동).
 * 하단 탭 바는 :app이 이 화면 아래에 붙인다(`.bd.tb`). 상태 수집은 [WorkoutHomeRoute]가 맡는다.
 *
 * @param now 진행 중 카드의 "운동 N분째"를 계산할 현재 시각. Route가 분마다 바꿔 넘긴다
 */
@Composable
fun WorkoutHomeScreen(
    uiState: WorkoutHomeUiState,
    actions: WorkoutHomeActions,
    now: Instant,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize().background(GTheme.colors.background)) {
        if (uiState.loadFailed) {
            GErrorState(
                onRetry = actions.onRetry,
                modifier = Modifier.align(Alignment.Center),
                title = stringResource(R.string.g_workout_load_failed),
            )
            return@Box
        }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, top = BODY_TOP, bottom = GTheme.spacing.gap),
            verticalArrangement = Arrangement.spacedBy(if (uiState.isFirstRun) FIRST_RUN_GAP else BODY_GAP),
        ) {
            Header(actions.onOpenSchedule)
            if (uiState.isOffline) GOfflineBanner(message = stringResource(R.string.g_workout_offline))
            if (uiState.recommendSaved) {
                GCallout(
                    uiState.recommendImported?.let {
                        recommendImportedMessage(
                            it,
                        )
                    } ?: stringResource(R.string.routine_list_recommend_saved),
                )
            }
            when {
                uiState.isLoading -> GLoadingState(message = null)
                uiState.isFirstRun -> FirstRunContent(uiState, actions)
                else -> MainContent(uiState, actions, now)
            }
        }
        uiState.goalSheet?.let { sheet ->
            val goal = uiState.goal?.takeIf { it.configured }
            WeeklyGoalSheet(
                sheet = sheet,
                onSelect = actions.onGoalSheetSelected,
                onSave = actions.onGoalSheetSave,
                onDismiss = actions.onGoalSheetDismissed,
                current = goal?.let { it.nextWeek?.targetCount ?: it.thisWeek?.targetCount },
                nextMonday = goal?.nextWeek?.weekStartDate,
            )
        }
        val unfinished = uiState.unfinished
        val date = uiState.date
        if (unfinished != null && date != null) {
            UnfinishedWorkoutSheet(
                workout = unfinished,
                today = date,
                onResume = actions.onResumeSession,
                onFinish = { actions.onFinishSession(unfinished.clientId) },
                onDiscard = { actions.onCancelSession(unfinished.clientId) },
                onDismiss = actions.onUnfinishedDismissed,
            )
        }
    }
}

/**
 * 목표 카드 아래의 본문. 진행 중이면 W1′-2(진행 중 카드와 이번 주), 오늘 일정이 있으면 W1(오늘 일정 타일과 이번 주),
 * 일정이 없거나 끝낸 날은 W1′-1(저장한 루틴마다 "시작"과 "빈 운동으로 시작")이다
 */
@Composable
private fun MainContent(
    state: WorkoutHomeUiState,
    actions: WorkoutHomeActions,
    now: Instant,
) {
    val today = state.today
    val active = today is TodayTile.Active
    when (val weekly = state.weekly) {
        WeeklyCard.Unset -> GoalChoiceCard(state, actions)
        is WeeklyCard.Progress ->
            WeeklyProgressCard(weekly, state.streakWeeks, state.goal, small = !active, onEdit = actions.onOpenGoalSheet.takeIf { !active })
        WeeklyCard.Unknown -> UnknownWeeklyCard()
    }
    if (state.goalNeeded && state.weekly != WeeklyCard.Unset) GoalNeededText(state)
    val dayTitle =
        state.date?.let { stringResource(R.string.w_tab_today_title, DAY_TITLE.format(it)) }
            ?: stringResource(R.string.g_workout_section_today)
    when (today) {
        is TodayTile.Active -> {
            TabSection(
                "01",
                stringResource(R.string.workout_home_section_active),
                stringResource(R.string.workout_home_active_started, today.startedAt.startClockText()),
            )
            ActiveTileView(today, now, actions.onResumeSession)
            WeekSection(state, actions)
        }
        is TodayTile.Scheduled -> {
            TabSection("01", dayTitle, stringResource(R.string.w_tab_all_routines_link), actions.onOpenRoutines)
            ScheduledTileView(today, actions)
            FButton(stringResource(R.string.w_tab_other_start), actions.onOpenStart, small = true)
            WeekSection(state, actions)
        }
        is TodayTile.Done, TodayTile.Free -> {
            TabSection("01", dayTitle, stringResource(R.string.w_tab_all_routines_link), actions.onOpenRoutines)
            TodayRoutinesCard(state, actions)
        }
    }
}

/**
 * W1′-1 "오늘" 카드: 꾸기 `f-calm` 34와 안내, 앞의 루틴 [TODAY_ROUTINE_LIMIT]개마다 "시작 ▶"(높이 40, 위 선),
 * 루틴이 더 있으면 "루틴 N개 더 보기 ›"(루틴 목록), 아래 "빈 운동으로 시작"
 */
@Composable
private fun TodayRoutinesCard(
    state: WorkoutHomeUiState,
    actions: WorkoutHomeActions,
) {
    val first =
        stringResource(if (state.today is TodayTile.Done) R.string.w_tab_today_done else R.string.w_tab_today_free)
    val next =
        state.nextSchedule?.let { schedule ->
            val date = state.date
            val day =
                if (date != null && date.month == schedule.date.month && date.year == schedule.date.year) {
                    NEXT_DAY.format(schedule.date)
                } else {
                    NEXT_MONTH_DAY.format(schedule.date)
                }
            stringResource(R.string.w_tab_next_schedule, day, schedule.routineName)
        }
    TabCard {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            GCharacter("f-calm", Modifier.size(34.dp), contentDescription = null)
            GText(
                if (next != null) "$first $next" else first,
                Modifier.weight(1f),
                style = t3(),
                color = GTheme.colors.subtleText,
            )
        }
        state.routines.take(TODAY_ROUTINE_LIMIT).forEach { routine ->
            RoutineRow(
                name = routine.name,
                detail = stringResource(R.string.workout_start_routine_summary, routine.exerciseCount, routine.setCount),
                divider = true,
                onStart = { actions.onStartRoutine(routine.id) },
            )
        }
        val hidden = state.routines.size - TODAY_ROUTINE_LIMIT
        if (hidden > 0) MoreRoutinesRow(hidden, actions.onOpenRoutines)
        FButton(stringResource(R.string.w_tab_free_start), actions.onStartFree, small = true)
    }
}

/** "루틴 N개 더 보기 ›": 루틴 줄과 같은 높이 40·위 선, 진한 파랑 13px 600. "내 루틴 전체 보기"와 같은 루틴 목록을 연다 */
@Composable
private fun MoreRoutinesRow(
    hidden: Int,
    onOpenRoutines: () -> Unit,
) {
    Column {
        Box(Modifier.fillMaxWidth().height(1.dp).background(GTheme.colors.line))
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 40.dp)
                .clickable(role = Role.Button, onClick = onOpenRoutines),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GText(
                stringResource(R.string.w_tab_more_routines, hidden),
                style = tabText(13f, FontWeight.SemiBold),
                color = GTheme.colors.primaryInk,
                maxLines = 1,
            )
        }
    }
}

/** W14: 목표 칩(1~7회), 첫 루틴 모눈 타일, 직접 만들기. 루틴 없이도 운동할 수 있게 아래에 "빈 운동으로 시작" 글자 단추를 둔다 */
@Composable
private fun FirstRunContent(
    state: WorkoutHomeUiState,
    actions: WorkoutHomeActions,
) {
    GoalChoiceCard(state, actions)
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = FIRST_TILE_HEIGHT)
            .clip(TILE_SHAPE),
    ) {
        GGridBackground(Modifier.matchParentSize(), color = GTheme.colors.sky, gridColor = GTheme.colors.heroGrid) {}
        GCharacter(
            "hiking",
            Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 12.dp, y = 14.dp)
                .size(FIRST_CHARACTER),
            contentDescription = null,
        )
        Column(
            Modifier.fillMaxWidth().heightIn(min = FIRST_TILE_HEIGHT).padding(TILE_PADDING),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.fillMaxWidth(FIRST_TEXT_FRACTION)) {
                GText(stringResource(R.string.g_workout_first_title), Modifier.semantics { heading() }, style = tileTitle(18))
                GText(stringResource(R.string.w_tab_first_body), Modifier.padding(top = 2.dp), style = tileDetail(), color = TILE_TEXT)
            }
            Spacer(Modifier.height(TILE_GAP))
            StartPill(
                stringResource(R.string.g_workout_first_recommend),
                stringResource(R.string.g_workout_first_recommend),
                actions.onRecommend,
                large = true,
                leadingIcon = "bolt",
            )
        }
    }
    FButton(stringResource(R.string.g_workout_first_manual), actions.onCreateRoutine)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        TextAction(stringResource(R.string.w_tab_free_start), actions.onStartFree, color = GTheme.colors.muted)
    }
}

/** 머리 행(높이 32): `운동` 20px 굵게 … 오른쪽 `.rb` 달력 단추. 달력은 한 달 일정(W22b)을 연다 */
@Composable
private fun Header(onOpenSchedule: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(HEADER_HEIGHT), verticalAlignment = Alignment.CenterVertically) {
        GText(
            stringResource(R.string.workout_title),
            Modifier.semantics { heading() },
            style = GTheme.typography.body.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold),
        )
        Spacer(Modifier.weight(1f))
        RoundButton("cal", stringResource(R.string.w_tab_calendar), onOpenSchedule, ROUND_BUTTON, 18)
    }
}

/** `.rb`: 흰 원, `0 1px 3px rgba(31,35,40,.08)` 그림자 */
@Composable
private fun RoundButton(
    icon: String,
    description: String,
    onClick: () -> Unit,
    size: Dp,
    iconSize: Int,
    background: Color = GTheme.colors.surface,
) {
    Box(
        Modifier
            .size(size)
            .gCssShadow(CircleShape, GCssShadow(y = 1.dp, blur = 3.dp, color = GTheme.colors.text.copy(alpha = ROUND_SHADOW_ALPHA)))
            .clip(CircleShape)
            .background(background)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        GIcon(icon, null, size = iconSize.dp)
    }
}

/**
 * `weekCard(n, goal, streak, {edit, small})`: 왼쪽에 `.ml`·큰 숫자·스트릭 알약, 오른쪽에 반원 게이지와 꾸기.
 * [small]이면 안쪽 10·14, 숫자 26, 게이지 96·11, 꾸기 36이고, 아니면 14·16, 34, 124·13, 46이다(W1′-1·W1′-2).
 * [onEdit]이 있으면 아래에 "주간 목표 주 3회 … 바꾸기 >" 줄을 둔다(W17로 간다). 목표를 채웠으면 꾸기가 `f-spark`다
 */
@Composable
private fun WeeklyProgressCard(
    weekly: WeeklyCard.Progress,
    streakWeeks: Int?,
    goal: WeeklyGoal?,
    small: Boolean,
    onEdit: (() -> Unit)?,
) {
    val count = weekly.count
    val description =
        if (count != null) {
            stringResource(R.string.weekly_goal_progress_description, count, weekly.target)
        } else {
            stringResource(R.string.weekly_goal_target_only, weekly.target)
        }
    WeeklyCardBox(
        horizontal = if (small) 14.dp else 16.dp,
        vertical = if (small) 10.dp else 14.dp,
    ) {
        Row(
            Modifier.semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TILE_GAP),
        ) {
            Column(Modifier.weight(1f)) {
                Column(Modifier.clearAndSetSemantics { contentDescription = description }) {
                    GText(
                        stringResource(R.string.g_workout_week_label),
                        style = tabText(11.5f, FontWeight.SemiBold),
                        color = GTheme.colors.muted,
                    )
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        val size = if (small) 26 else 34
                        GText(
                            count?.toString() ?: stringResource(R.string.g_workout_week_count_unknown),
                            Modifier.alignByBaseline(),
                            style =
                                GTheme.typography.number.copy(
                                    fontSize = size.sp,
                                    lineHeight = (size * NUMBER_LINE_HEIGHT).sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                            maxLines = 1,
                        )
                        GText(
                            stringResource(R.string.g_workout_week_target, weekly.target),
                            Modifier.alignByBaseline(),
                            style = tabText(14f, FontWeight.Normal),
                            maxLines = 1,
                        )
                    }
                }
                if (streakWeeks != null) StreakPill(streakWeeks, Modifier.padding(top = 2.dp))
            }
            val achieved = count != null && count >= weekly.target
            GHalfGauge(
                progress = if (count != null && weekly.target > 0) count.toFloat() / weekly.target else 0f,
                width = if (small) 96.dp else 124.dp,
                strokeWidth = if (small) 11.dp else 13.dp,
            ) {
                GCharacter(
                    if (achieved) "f-spark" else "f-smile",
                    Modifier
                        .align(Alignment.BottomStart)
                        .offset(x = if (small) 30.dp else 39.dp, y = 4.dp)
                        .size(if (small) 36.dp else 46.dp),
                    contentDescription = null,
                )
            }
        }
        // 처음 정한 주는 서버가 이번 주를 1회로 준다. 고른 값과 다르게 보이는 이유를 기존 문구로 알린다(리뷰 F2)
        if (goal?.thisWeek?.firstWeek == true && goal.progress?.achieved != true) Hint(stringResource(R.string.weekly_goal_first_week))
        val next = goal?.nextWeek?.targetCount
        if (next != null && next != weekly.target) Hint(stringResource(R.string.weekly_goal_next_week, next))
        if (onEdit != null) GoalEditRow(weekly.target, onEdit)
    }
}

/** 목표 카드 아래 줄: 위 1px 선, 위 여백 6, 높이 30, 12.5px. "주간 목표"(회색) "주 3회"(굵게) … "바꾸기 >"(진한 파랑) */
@Composable
private fun GoalEditRow(
    target: Int,
    onEdit: () -> Unit,
) {
    Column {
        Box(Modifier.fillMaxWidth().height(1.dp).background(GTheme.colors.line))
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .heightIn(min = 30.dp)
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.w_tab_goal_change), onClick = onEdit),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GText(stringResource(R.string.w_tab_goal_label), style = tabText(12.5f), color = GTheme.colors.muted)
            GText(stringResource(R.string.w_tab_goal_value, target), style = tabText(12.5f, FontWeight.Bold))
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                GText(
                    stringResource(R.string.w_tab_goal_change),
                    style = tabText(12.5f, FontWeight.SemiBold),
                    color = GTheme.colors.primaryInk,
                )
                GIcon("chev", null, tint = GTheme.colors.primaryInk, size = 12.dp)
            }
        }
    }
}

/** 스트릭 알약: 연한 분홍 바탕, #C2476A 11.5px 700, 채운 불꽃 13 */
@Composable
private fun StreakPill(
    weeks: Int,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .clip(CircleShape)
            .background(GTheme.colors.pinkSoft)
            .padding(horizontal = 9.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GFlame(size = 13.dp)
        GText(stringResource(R.string.g_workout_streak, weeks), style = tabText(11.5f, FontWeight.Bold), color = STREAK_INK, maxLines = 1)
    }
}

@Composable
private fun UnknownWeeklyCard() {
    WeeklyCardBox {
        GText(stringResource(R.string.g_workout_week_label), style = tabText(11.5f, FontWeight.SemiBold), color = GTheme.colors.muted)
        GText(stringResource(R.string.g_workout_week_unknown), color = GTheme.colors.muted)
    }
}

/** `.card` 변형: 모서리 22, 안쪽 14·16(작게는 10·14) */
@Composable
private fun WeeklyCardBox(
    modifier: Modifier = Modifier,
    horizontal: Dp = 16.dp,
    vertical: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .gCssShadow(WEEKLY_SHAPE, GCssShadow(y = 1.dp, blur = 3.dp, color = GTheme.colors.cardShadow))
            .clip(WEEKLY_SHAPE)
            .background(GTheme.colors.surface)
            .padding(horizontal = horizontal, vertical = vertical),
        verticalArrangement = Arrangement.spacedBy(TILE_GAP),
        content = content,
    )
}

/**
 * W14 "주 몇 번 운동할까요?" 칩 카드. 고르면 바로 저장한다(결정 10). 바꾼 목표는 다음 주부터 적용된다(Q-GROWTH-10).
 * 칩은 `.fchip`(높이 34, 안쪽 1px #DDE3EA, 고른 칩은 회색 바탕)이다. 시안 W17 메모대로 요구사항의 1~7회를 7칸으로 둔다(REQ-COACH-16)
 */
@Composable
private fun GoalChoiceCard(
    state: WorkoutHomeUiState,
    actions: WorkoutHomeActions,
) {
    val goal = state.goal?.takeIf { it.configured }
    val selected = goal?.nextWeek?.targetCount ?: goal?.thisWeek?.targetCount
    WeeklyCardBox {
        GText(stringResource(R.string.g_workout_goal_question), style = tabText(14f, FontWeight.SemiBold))
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(GOAL_CHIP_GAP)) {
            GOAL_OPTIONS.forEach { count ->
                FChip(
                    stringResource(R.string.weekly_goal_count_option, count),
                    selected = count == selected,
                    enabled = !state.goalSaving,
                    onClick = { actions.onGoalSelected(count) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        val error = state.goalError
        when {
            error != null ->
                GText(
                    stringResource(
                        when (error) {
                            GoalSaveError.CONNECTION -> R.string.weekly_goal_save_offline
                            GoalSaveError.OUT_OF_RANGE -> R.string.weekly_goal_save_out_of_range
                            GoalSaveError.FAILED -> R.string.weekly_goal_save_failed
                        },
                    ),
                    style = t4(),
                    color = GTheme.colors.danger,
                )
            state.goalNeeded -> GoalNeededText(state)
            goal?.thisWeek?.firstWeek == true -> Hint(stringResource(R.string.weekly_goal_sheet_first_week))
            goal != null && goal.nextWeek?.targetCount != goal.thisWeek?.targetCount && goal.nextWeek != null ->
                Hint(stringResource(R.string.weekly_goal_next_week, goal.nextWeek.targetCount))
            else -> Hint(stringResource(R.string.g_workout_goal_hint))
        }
    }
}

@Composable
private fun Hint(text: String) {
    GText(text, style = t4(), color = GTheme.colors.muted)
}

@Composable
private fun GoalNeededText(state: WorkoutHomeUiState) {
    GText(
        stringResource(if (state.goal == null) R.string.weekly_goal_load_failed else R.string.g_workout_goal_needed),
        style = tabText(11.5f, FontWeight.SemiBold),
        color = GTheme.colors.primaryInk,
    )
}

@Composable
private fun FChip(
    text: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .heightIn(min = FCHIP_HEIGHT)
            .clip(CircleShape)
            .then(
                if (selected) {
                    Modifier.background(GTheme.colors.neutral)
                } else {
                    Modifier.border(1.dp, FBTN_BORDER, CircleShape)
                },
            ).selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        GText(
            text,
            style = tabText(13f, if (selected) FontWeight.SemiBold else FontWeight.Medium),
            color = if (selected) GTheme.colors.text else GTheme.colors.subtleText,
            maxLines = 1,
        )
    }
}

/**
 * 오늘 일정 타일(W1 `.tile.act`): 하늘색 모눈, 모서리 24, 안쪽 14, 높이 128. 오른쪽 위 `.rb` 루틴 열기, 아래 "시작하기 ▶",
 * 오른쪽 아래에 꾸기 `hiking` 92
 */
@Composable
private fun ScheduledTileView(
    tile: TodayTile.Scheduled,
    actions: WorkoutHomeActions,
) {
    val detail =
        if (tile.estimatedMinutes > 0) {
            stringResource(R.string.g_workout_exercise_progress_minutes, 0, tile.totalExercises, tile.estimatedMinutes)
        } else {
            stringResource(R.string.g_workout_exercise_progress, 0, tile.totalExercises)
        }
    Box(Modifier.fillMaxWidth().heightIn(min = TODAY_TILE_HEIGHT).clip(TILE_SHAPE)) {
        GGridBackground(Modifier.matchParentSize(), color = GTheme.colors.sky, gridColor = GTheme.colors.heroGrid) {}
        GCharacter(
            "hiking",
            Modifier
                .align(Alignment.BottomEnd)
                .offset(x = (-38).dp, y = 14.dp)
                .size(TODAY_CHARACTER),
            contentDescription = null,
        )
        Column(
            Modifier.fillMaxWidth().heightIn(min = TODAY_TILE_HEIGHT).padding(TILE_PADDING),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.padding(end = ROUND_BUTTON)) {
                GText(tile.name, style = tileTitle(18))
                GText(detail, style = tileDetail(), color = TILE_TEXT)
            }
            Spacer(Modifier.height(TILE_GAP))
            StartPill(
                stringResource(R.string.g_workout_start),
                stringResource(R.string.workout_start_action_description, tile.name),
                { actions.onStartSchedule(tile.scheduleId) },
                large = true,
            )
        }
        Box(Modifier.align(Alignment.TopEnd).padding(12.dp)) {
            RoundButton(
                "chev",
                stringResource(R.string.g_workout_open_routine, tile.name),
                { actions.onOpenRoutine(tile.routineId) },
                ROUND_BUTTON,
                16,
            )
        }
    }
}

/**
 * W1′-2 진행 중 카드: 하늘색 모눈 타일(높이 132)에 진한 파랑 "● 운동 N분째", 루틴 이름 18px, "k / n 종목 · 끝낸 세트 m개",
 * 아래에 "돌아가기" 알약 하나. 오른쪽 아래에 꾸기 `hiking` 92
 */
@Composable
private fun ActiveTileView(
    tile: TodayTile.Active,
    now: Instant,
    onResume: () -> Unit,
) {
    val detail =
        if (tile.totalExercises > 0) {
            stringResource(R.string.workout_home_active_progress, tile.doneExercises, tile.totalExercises, tile.completedSets)
        } else {
            stringResource(R.string.workout_home_active_empty)
        }
    Box(Modifier.fillMaxWidth().heightIn(min = ACTIVE_TILE_HEIGHT).clip(TILE_SHAPE)) {
        GGridBackground(Modifier.matchParentSize(), color = GTheme.colors.sky, gridColor = GTheme.colors.heroGrid) {}
        GCharacter(
            "hiking",
            Modifier
                .align(Alignment.BottomEnd)
                .offset(x = (-28).dp, y = 14.dp)
                .size(TODAY_CHARACTER),
            contentDescription = null,
        )
        Column(
            Modifier.fillMaxWidth().heightIn(min = ACTIVE_TILE_HEIGHT).padding(TILE_PADDING),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(LIVE_DOT).clip(CircleShape).background(GTheme.colors.primaryInk))
                    GText(
                        stringResource(R.string.workout_home_active_elapsed, elapsedMinutes(tile.startedAt, now)),
                        style = tileDetail(),
                        color = GTheme.colors.primaryInk,
                        maxLines = 1,
                    )
                }
                GText(tile.routineName ?: stringResource(R.string.workout_free_title), style = tileTitle(18))
                GText(detail, style = tileDetail(), color = TILE_TEXT)
            }
            Spacer(Modifier.height(TILE_GAP))
            StartPill(
                stringResource(R.string.workout_home_resume),
                stringResource(R.string.workout_home_resume),
                onResume,
                large = true,
            )
        }
    }
}

/** "02 이번 주"(W1′-2): 오른쪽 "루틴 N개", 2열 격자(간격 8)에 남은 일정 타일과 마지막의 "내 루틴 N개 전체 보기" 점선 타일 */
@Composable
private fun WeekSection(
    state: WorkoutHomeUiState,
    actions: WorkoutHomeActions,
) {
    TabSection(
        "02",
        stringResource(R.string.g_workout_section_week),
        stringResource(R.string.w_tab_routine_count, state.weekRoutineCount).takeIf { state.weekRoutineCount > 0 },
    )
    val cells: List<WeekTile?> = state.weekTiles + null
    Column(verticalArrangement = Arrangement.spacedBy(TILE_GAP)) {
        cells.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(TILE_GAP)) {
                row.forEach { tile ->
                    val cellModifier = Modifier.weight(1f).fillMaxHeight()
                    if (tile != null) {
                        WeekTileView(tile, actions.onOpenSchedule, cellModifier)
                    } else {
                        AllRoutinesTile(state.routines.size, actions.onOpenRoutines, cellModifier)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** `.tile`: 흰 바탕, 높이 96. 이름 15px, `.tp` "요일 · N종목", 아래에 `cells`와 "k / n" */
@Composable
private fun WeekTileView(
    tile: WeekTile,
    onOpenSchedule: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val name = tile.name ?: stringResource(R.string.schedule_routine_missing)
    val day = tile.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.KOREAN)
    Box(
        modifier
            .heightIn(min = WEEK_TILE_HEIGHT)
            .gCssShadow(TILE_SHAPE, GCssShadow(y = 1.dp, blur = 3.dp, color = GTheme.colors.cardShadow))
            .clip(TILE_SHAPE)
            .background(GTheme.colors.surface)
            .clickable(role = Role.Button, onClick = onOpenSchedule),
    ) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = WEEK_TILE_HEIGHT).padding(TILE_PADDING),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.padding(end = SMALL_ROUND_BUTTON)) {
                GText(name, style = tileTitle(15))
                GText(
                    stringResource(R.string.g_workout_week_tile_detail, day, tile.totalExercises),
                    style = tileDetail(),
                    color = GTheme.colors.muted,
                )
            }
            Spacer(Modifier.height(TILE_GAP))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                GProgressCells(tile.totalExercises, tile.doneExercises)
                GText(
                    stringResource(R.string.g_workout_week_tile_progress, tile.doneExercises, tile.totalExercises),
                    style = tabText(11.5f, FontWeight.Bold),
                    color = GTheme.colors.muted,
                    maxLines = 1,
                )
            }
        }
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
                .size(SMALL_ROUND_BUTTON)
                .clip(CircleShape)
                .background(GTheme.colors.neutral),
            contentAlignment = Alignment.Center,
        ) {
            GIcon("chev", null, size = 14.dp)
        }
    }
}

/** `.tile.dash`: 안쪽 1.5 #CFD8E3 테두리, 가운데 `dumb` 20과 진한 파랑 12.5px 700 "내 루틴 N개 / 전체 보기" */
@Composable
private fun AllRoutinesTile(
    count: Int,
    onOpenRoutines: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .heightIn(min = WEEK_TILE_HEIGHT)
            .clip(TILE_SHAPE)
            .border(1.5.dp, DASH_BORDER, TILE_SHAPE)
            .clickable(role = Role.Button, onClick = onOpenRoutines)
            .padding(TILE_PADDING),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GIcon("dumb", null, tint = GTheme.colors.primaryInk, size = 20.dp)
        GText(
            stringResource(R.string.w_tab_all_routines_tile, count),
            style = tabText(12.5f, FontWeight.Bold),
            color = GTheme.colors.primaryInk,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun tileTitle(size: Int) = GTheme.typography.body.copy(fontSize = size.sp, fontWeight = FontWeight.Bold)

/** `.tp` 12px 600 */
@Composable
private fun tileDetail() = tabText(12f, FontWeight.SemiBold)

/** "10월 28일 수요일" */
private val DAY_TITLE: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일 EEEE", Locale.KOREAN)

/** 다음 일정이 같은 달이면 "30일(금)", 아니면 "11월 2일(월)" */
private val NEXT_DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("d일(E)", Locale.KOREAN)
private val NEXT_MONTH_DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일(E)", Locale.KOREAN)

/** `.bd`: 위 6, 항목 간격 10(v3), W14는 12 */
private val BODY_TOP = 6.dp
private val BODY_GAP = 10.dp
private val FIRST_RUN_GAP = 12.dp
private val HEADER_HEIGHT = 32.dp
private val ROUND_BUTTON = 36.dp
private val SMALL_ROUND_BUTTON = 30.dp
private const val ROUND_SHADOW_ALPHA = 0.08f
private const val NUMBER_LINE_HEIGHT = 1.2f
private val WEEKLY_SHAPE = RoundedCornerShape(22.dp)
private val TILE_SHAPE = RoundedCornerShape(24.dp)
private val TILE_PADDING = 14.dp
private val TILE_GAP = 8.dp
private val TODAY_TILE_HEIGHT = 128.dp
private val ACTIVE_TILE_HEIGHT = 132.dp
private val LIVE_DOT = 7.dp
private val TODAY_CHARACTER = 92.dp
private val WEEK_TILE_HEIGHT = 96.dp
private val FIRST_TILE_HEIGHT = 150.dp
private val FIRST_CHARACTER = 120.dp
private const val FIRST_TEXT_FRACTION = 0.64f
private val FCHIP_HEIGHT = 34.dp
private val GOAL_CHIP_GAP = 5.dp
private val GOAL_OPTIONS = 1..7

/** `.tile.act .tp` #3F5368 */
private val TILE_TEXT = Color(0xFF3F5368)

/** 스트릭 알약 글자 #C2476A */
private val STREAK_INK = Color(0xFFC2476A)

/** `.tile.dash` 안쪽 테두리 #CFD8E3 */
private val DASH_BORDER = Color(0xFFCFD8E3)
