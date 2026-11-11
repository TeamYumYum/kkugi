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
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonSize
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GCssShadow
import com.nyamnyam.designsystem.g.GErrorState
import com.nyamnyam.designsystem.g.GFlame
import com.nyamnyam.designsystem.g.GGridBackground
import com.nyamnyam.designsystem.g.GHalfGauge
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GLoadingState
import com.nyamnyam.designsystem.g.GNumberedHeading
import com.nyamnyam.designsystem.g.GOfflineBanner
import com.nyamnyam.designsystem.g.GProgressCells
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.gCssShadow
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.WeeklyGoal
import com.nyamnyam.feature.workout.ui.routinelist.GoalSaveError
import com.nyamnyam.feature.workout.ui.routinelist.WeeklyGoalSheet
import java.time.format.TextStyle
import java.util.Locale

/**
 * 운동 탭의 콜백 묶음. 화면은 상태와 이 콜백만 받는다(규칙 screen-no-viewmodel-param).
 * 시안에 없는 화면(날짜별 일정, 루틴 목록)의 진입점은 플랜 S15P31E101-641 결정 8을 따른다.
 */
data class WorkoutHomeActions(
    val onOpenRecords: () -> Unit = {},
    val onOpenSchedule: () -> Unit = {},
    val onOpenRoutines: () -> Unit = {},
    val onOpenRoutine: (Long) -> Unit = {},
    val onCreateRoutine: () -> Unit = {},
    val onStartSchedule: (Long) -> Unit = {},
    val onStartFree: () -> Unit = {},
    val onResumeSession: () -> Unit = {},
    val onFinishSession: (String) -> Unit = {},
    val onCancelSession: (String) -> Unit = {},
    val onRecommend: () -> Unit = {},
    val onGoalSelected: (Int) -> Unit = {},
    val onOpenGoalSheet: () -> Unit = {},
    val onGoalSheetSelected: (Int) -> Unit = {},
    val onGoalSheetSave: () -> Unit = {},
    val onGoalSheetDismissed: () -> Unit = {},
    val onRetry: () -> Unit = {},
)

/**
 * 운동 탭(시안 G W1). 루틴이 없으면([WorkoutHomeUiState.isFirstRun]) W14를 그린다.
 * 하단 탭 바는 :app이 이 화면 아래에 붙인다(`.bd.tb`). 상태 수집은 [WorkoutHomeRoute]가 맡는다.
 */
@Composable
fun WorkoutHomeScreen(
    uiState: WorkoutHomeUiState,
    actions: WorkoutHomeActions,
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
            verticalArrangement = Arrangement.spacedBy(BODY_GAP),
        ) {
            Header(actions.onOpenRecords)
            if (uiState.isOffline) GOfflineBanner(message = stringResource(R.string.g_workout_offline))
            if (uiState.recommendSaved) GCallout(stringResource(R.string.routine_list_recommend_saved))
            when {
                uiState.isLoading -> GLoadingState(message = null)
                uiState.isFirstRun -> FirstRunContent(uiState, actions)
                else -> MainContent(uiState, actions)
            }
        }
        uiState.goalSheet?.let { sheet ->
            WeeklyGoalSheet(
                sheet = sheet,
                onSelect = actions.onGoalSheetSelected,
                onSave = actions.onGoalSheetSave,
                onDismiss = actions.onGoalSheetDismissed,
            )
        }
    }
}

/** W1 본문: 이번 주 카드, 01 오늘, 02 이번 주 */
@Composable
private fun MainContent(
    state: WorkoutHomeUiState,
    actions: WorkoutHomeActions,
) {
    when (val weekly = state.weekly) {
        WeeklyCard.Unset -> GoalChoiceCard(state, actions)
        is WeeklyCard.Progress -> WeeklyProgressCard(weekly, state.streakWeeks, state.goal)
        WeeklyCard.Unknown -> UnknownWeeklyCard()
    }
    SectionRow("01", stringResource(R.string.g_workout_section_today), stringResource(R.string.schedule_open), actions.onOpenSchedule)
    TodayTileView(state.today, actions)
    val today = state.today
    if (today is TodayTile.Active) {
        Row(horizontalArrangement = Arrangement.spacedBy(TILE_GAP)) {
            GButton(
                stringResource(R.string.session_finish_workout),
                { actions.onFinishSession(today.clientId) },
                Modifier.weight(1f),
                tone = GButtonTone.Line,
                size = GButtonSize.Small,
            )
            GButton(
                stringResource(R.string.workout_cancel),
                { actions.onCancelSession(today.clientId) },
                Modifier.weight(1f),
                tone = GButtonTone.Line,
                size = GButtonSize.Small,
            )
        }
    }
    SectionRow(
        "02",
        stringResource(R.string.g_workout_section_week),
        stringResource(R.string.g_workout_routine_count, state.routineCount),
        actions.onOpenRoutines,
    )
    WeekGrid(state.weekTiles, actions)
    if (state.goalNeeded && state.weekly != WeeklyCard.Unset) GoalNeededText(state)
    if (today is TodayTile.Scheduled) FreeStartButton(actions.onStartFree)
}

/** W14: 목표 칩, 첫 루틴 모눈 타일, 직접 만들기 */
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
                GText(stringResource(R.string.g_workout_first_body), Modifier.padding(top = 2.dp), style = tileDetail(), color = TILE_TEXT)
            }
            Spacer(Modifier.height(TILE_GAP))
            PillButton(stringResource(R.string.g_workout_first_recommend), actions.onRecommend, leadingIcon = "bolt")
        }
    }
    OutlinePillButton(stringResource(R.string.g_workout_first_manual), actions.onCreateRoutine)
    FreeStartButton(actions.onStartFree)
}

/** 머리 행(높이 32): `운동` 20px 굵게 … 오른쪽 `.rb` 달력 단추. 달력은 운동 기록 목록(W10)을 연다 */
@Composable
private fun Header(onOpenRecords: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(HEADER_HEIGHT), verticalAlignment = Alignment.CenterVertically) {
        GText(
            stringResource(R.string.workout_title),
            Modifier.semantics { heading() },
            style = GTheme.typography.body.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold),
        )
        Spacer(Modifier.weight(1f))
        RoundButton("cal", stringResource(R.string.record_open), onOpenRecords, ROUND_BUTTON, 18)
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

/** 이번 주 카드: 왼쪽에 `.ml`·큰 숫자·스트릭 알약, 오른쪽에 반원 게이지(124·13)와 꾸기 `f-smile` 46 */
@Composable
private fun WeeklyProgressCard(
    weekly: WeeklyCard.Progress,
    streakWeeks: Int?,
    goal: WeeklyGoal?,
) {
    val count = weekly.count
    val description =
        if (count != null) {
            stringResource(R.string.weekly_goal_progress_description, count, weekly.target)
        } else {
            stringResource(R.string.weekly_goal_target_only, weekly.target)
        }
    WeeklyCardBox(Modifier.semantics(mergeDescendants = true) {}) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TILE_GAP)) {
            Column(Modifier.weight(1f).clearAndSetSemantics { contentDescription = description }) {
                GText(stringResource(R.string.g_workout_week_label), style = small(11.5f, FontWeight.SemiBold), color = GTheme.colors.muted)
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    GText(
                        count?.toString() ?: stringResource(R.string.g_workout_week_count_unknown),
                        Modifier.alignByBaseline(),
                        style = GTheme.typography.number.copy(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                    )
                    GText(
                        stringResource(R.string.g_workout_week_target, weekly.target),
                        Modifier.alignByBaseline(),
                        style = small(14f, FontWeight.Normal),
                        maxLines = 1,
                    )
                }
            }
            GHalfGauge(
                progress = if (count != null && weekly.target > 0) count.toFloat() / weekly.target else 0f,
                width = GAUGE_WIDTH,
                strokeWidth = GAUGE_STROKE,
            ) {
                GCharacter(
                    "f-smile",
                    Modifier
                        .align(Alignment.BottomStart)
                        .offset(x = GAUGE_CHARACTER_X, y = 4.dp)
                        .size(GAUGE_CHARACTER),
                    contentDescription = null,
                )
            }
        }
        if (streakWeeks != null) StreakPill(streakWeeks)
        // 처음 정한 주는 서버가 이번 주를 1회로 준다. 고른 값과 다르게 보이는 이유를 기존 문구로 알린다(리뷰 F2)
        if (goal?.thisWeek?.firstWeek == true && goal.progress?.achieved != true) Hint(stringResource(R.string.weekly_goal_first_week))
        val next = goal?.nextWeek?.targetCount
        if (next != null && next != weekly.target) Hint(stringResource(R.string.weekly_goal_next_week, next))
    }
}

/** 스트릭 알약: 연한 분홍 바탕, #C2476A 11.5px 700, 채운 불꽃 13 */
@Composable
private fun StreakPill(weeks: Int) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(GTheme.colors.pinkSoft)
            .padding(horizontal = 9.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GFlame(size = 13.dp)
        GText(stringResource(R.string.g_workout_streak, weeks), style = small(11.5f, FontWeight.Bold), color = STREAK_INK, maxLines = 1)
    }
}

@Composable
private fun UnknownWeeklyCard() {
    WeeklyCardBox {
        GText(stringResource(R.string.g_workout_week_label), style = small(11.5f, FontWeight.SemiBold), color = GTheme.colors.muted)
        GText(stringResource(R.string.g_workout_week_unknown), color = GTheme.colors.muted)
    }
}

/** `.card` 변형: 모서리 22, 안쪽 14·16 */
@Composable
private fun WeeklyCardBox(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .gCssShadow(WEEKLY_SHAPE, GCssShadow(y = 1.dp, blur = 3.dp, color = GTheme.colors.cardShadow))
            .clip(WEEKLY_SHAPE)
            .background(GTheme.colors.surface)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(TILE_GAP),
        content = content,
    )
}

/**
 * W14 "주 몇 번 운동할까요?" 칩 카드. 고르면 바로 저장한다(결정 10). 바꾼 목표는 다음 주부터 적용된다(Q-GROWTH-10).
 * 칩은 `.fchip`(높이 34, 안쪽 1px #DDE3EA, 고른 칩은 회색 바탕)이다.
 */
@Composable
private fun GoalChoiceCard(
    state: WorkoutHomeUiState,
    actions: WorkoutHomeActions,
) {
    val goal = state.goal?.takeIf { it.configured }
    val selected = goal?.nextWeek?.targetCount ?: goal?.thisWeek?.targetCount
    WeeklyCardBox {
        GText(stringResource(R.string.g_workout_goal_question), style = small(14f, FontWeight.SemiBold))
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
        // 시안의 2~5회 칩에 더해 1~7회 시트를 여는 칩을 둔다(REQ-COACH-16, 리뷰 F1). 고른 값이 칩 밖이면 그 값을 보인다
        val other = selected?.takeIf { it !in GOAL_OPTIONS }
        FChip(
            if (other != null) stringResource(R.string.weekly_goal_count_option, other) else stringResource(R.string.g_workout_goal_other),
            selected = other != null,
            enabled = !state.goalSaving,
            onClick = actions.onOpenGoalSheet,
        )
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
                    style = small(11.5f, FontWeight.Normal),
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
    GText(text, style = small(11.5f, FontWeight.Normal), color = GTheme.colors.muted)
}

@Composable
private fun GoalNeededText(state: WorkoutHomeUiState) {
    GText(
        stringResource(if (state.goal == null) R.string.weekly_goal_load_failed else R.string.g_workout_goal_needed),
        style = small(11.5f, FontWeight.SemiBold),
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
                    Modifier.border(1.dp, FCHIP_BORDER, CircleShape)
                },
            ).selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        GText(
            text,
            style = small(13f, if (selected) FontWeight.SemiBold else FontWeight.Medium),
            color = if (selected) GTheme.colors.text else GTheme.colors.subtleText,
            maxLines = 1,
        )
    }
}

/** `sec(no, t, right)`에서 오른쪽 글자를 누를 수 있는 링크로 쓴다(결정 6·8). 누를 수 있는 글자는 진한 파랑이다 */
@Composable
private fun SectionRow(
    number: String,
    title: String,
    link: String,
    onLink: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(top = SECTION_TOP), verticalAlignment = Alignment.CenterVertically) {
        GNumberedHeading(number, title, Modifier.weight(1f))
        GText(
            link,
            Modifier.clickable(role = Role.Button, onClick = onLink),
            style = small(11.5f, FontWeight.SemiBold),
            color = GTheme.colors.primaryInk,
            maxLines = 1,
        )
    }
}

/** `.tile.act`: 하늘색 모눈, 모서리 24, 안쪽 14, 높이 128. 오른쪽 아래에 꾸기 `hiking` 92 */
@Composable
private fun TodayTileView(
    tile: TodayTile,
    actions: WorkoutHomeActions,
) {
    val title: String
    val detail: String
    val pill: String
    val onPill: () -> Unit
    var openRoutine: Long? = null
    when (tile) {
        is TodayTile.Active -> {
            title = tile.routineName ?: stringResource(R.string.workout_free_title)
            detail = stringResource(R.string.g_workout_exercise_progress, tile.doneExercises, tile.totalExercises)
            pill = stringResource(R.string.workout_resume)
            onPill = actions.onResumeSession
        }
        is TodayTile.Scheduled -> {
            title = tile.name
            detail =
                if (tile.estimatedMinutes > 0) {
                    stringResource(R.string.g_workout_exercise_progress_minutes, 0, tile.totalExercises, tile.estimatedMinutes)
                } else {
                    stringResource(R.string.g_workout_exercise_progress, 0, tile.totalExercises)
                }
            pill = stringResource(R.string.g_workout_start)
            onPill = { actions.onStartSchedule(tile.scheduleId) }
            openRoutine = tile.routineId
        }
        is TodayTile.Done -> {
            title = tile.name ?: stringResource(R.string.schedule_routine_missing)
            detail = stringResource(R.string.g_workout_done_detail)
            pill = stringResource(R.string.workout_free_start)
            onPill = actions.onStartFree
        }
        TodayTile.Free -> {
            title = stringResource(R.string.g_workout_free_tile_title)
            detail = stringResource(R.string.workout_free_description)
            pill = stringResource(R.string.workout_free_start)
            onPill = actions.onStartFree
        }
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
            Column(Modifier.padding(end = if (openRoutine != null) ROUND_BUTTON else 0.dp)) {
                GText(title, style = tileTitle(18))
                GText(detail, style = tileDetail(), color = TILE_TEXT)
            }
            Spacer(Modifier.height(TILE_GAP))
            PillButton(pill, onPill)
        }
        val routineId = openRoutine
        if (routineId != null) {
            Box(Modifier.align(Alignment.TopEnd).padding(12.dp)) {
                RoundButton(
                    "chev",
                    stringResource(R.string.g_workout_open_routine, title),
                    { actions.onOpenRoutine(routineId) },
                    ROUND_BUTTON,
                    16,
                )
            }
        }
    }
}

/** `.pillbtn`: 잉크 바탕 알약, 흰 13px 700, 안쪽 9·16, 재생 삼각형 */
@Composable
private fun PillButton(
    text: String,
    onClick: () -> Unit,
    leadingIcon: String? = null,
) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(GTheme.colors.ink)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) GIcon(leadingIcon, null, tint = GTheme.colors.surface, size = 14.dp)
        GText(text, style = small(13f, FontWeight.Bold), color = GTheme.colors.surface, maxLines = 1)
        if (leadingIcon == null) GIcon("play", null, tint = GTheme.colors.surface, size = 12.dp)
    }
}

/** `.fbtn`: 높이 40 흰 알약, 안쪽 1px #DDE3EA, 14px 600, 더하기 16 */
@Composable
private fun OutlinePillButton(
    text: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .background(GTheme.colors.surface)
            .border(1.dp, FCHIP_BORDER, CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GIcon("plus", null, size = 16.dp)
        GText(text, style = small(14f, FontWeight.SemiBold), maxLines = 1)
    }
}

/** 시안에 없는 보조 단추. 자유 운동을 잃지 않도록 둔다(결정 12) */
@Composable
private fun FreeStartButton(onStartFree: () -> Unit) {
    GButton(
        stringResource(R.string.workout_free_start),
        onStartFree,
        Modifier.fillMaxWidth(),
        tone = GButtonTone.Line,
        size = GButtonSize.Small,
    )
}

/** 2열 격자(간격 8): 이번 주 일정 타일과 마지막의 추천 점선 타일 */
@Composable
private fun WeekGrid(
    tiles: List<WeekTile>,
    actions: WorkoutHomeActions,
) {
    val cells: List<WeekTile?> = tiles + null
    Column(verticalArrangement = Arrangement.spacedBy(TILE_GAP)) {
        cells.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(TILE_GAP)) {
                row.forEach { tile ->
                    val cellModifier = Modifier.weight(1f).fillMaxHeight()
                    if (tile !=
                        null
                    ) {
                        WeekTileView(tile, actions.onOpenSchedule, cellModifier)
                    } else {
                        RecommendTile(actions.onRecommend, cellModifier)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** `.tile`: 흰 바탕, 높이 100. 이름 15px, `.tp` "요일 · N종목", 아래에 `cells`와 "k / n" */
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
                    style = small(11.5f, FontWeight.Bold),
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

/** `.tile.dash`: 안쪽 1.5 #CFD8E3 테두리, 가운데 `bolt` 20과 진한 파랑 12.5px 700 */
@Composable
private fun RecommendTile(
    onRecommend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .heightIn(min = WEEK_TILE_HEIGHT)
            .clip(TILE_SHAPE)
            .border(1.5.dp, DASH_BORDER, TILE_SHAPE)
            .clickable(role = Role.Button, onClick = onRecommend)
            .padding(TILE_PADDING),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GIcon("bolt", null, tint = GTheme.colors.primaryInk, size = 20.dp)
        GText(
            stringResource(R.string.routine_recommend_open),
            style = small(12.5f, FontWeight.Bold),
            color = GTheme.colors.primaryInk,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun small(
    size: Float,
    weight: FontWeight,
) = GTheme.typography.body.copy(fontSize = size.sp, fontWeight = weight)

@Composable
private fun tileTitle(size: Int) = GTheme.typography.body.copy(fontSize = size.sp, fontWeight = FontWeight.Bold)

/** `.tp` 12px 600 */
@Composable
private fun tileDetail() = GTheme.typography.body.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold)

/** `.bd`: 위 6, 항목 간격 12 */
private val BODY_TOP = 6.dp
private val BODY_GAP = 12.dp
private val HEADER_HEIGHT = 32.dp
private val ROUND_BUTTON = 36.dp
private val SMALL_ROUND_BUTTON = 30.dp
private const val ROUND_SHADOW_ALPHA = 0.08f
private val WEEKLY_SHAPE = RoundedCornerShape(22.dp)
private val TILE_SHAPE = RoundedCornerShape(24.dp)
private val TILE_PADDING = 14.dp
private val TILE_GAP = 8.dp
private val SECTION_TOP = 4.dp
private val TODAY_TILE_HEIGHT = 128.dp
private val TODAY_CHARACTER = 92.dp
private val WEEK_TILE_HEIGHT = 100.dp
private val FIRST_TILE_HEIGHT = 150.dp
private val FIRST_CHARACTER = 120.dp
private const val FIRST_TEXT_FRACTION = 0.64f
private val GAUGE_WIDTH = 124.dp
private val GAUGE_STROKE = 13.dp
private val GAUGE_CHARACTER = 46.dp
private val GAUGE_CHARACTER_X = 39.dp
private val FCHIP_HEIGHT = 34.dp
private val GOAL_OPTIONS = listOf(2, 3, 4, 5)

/** `.tile.act .tp` #3F5368 */
private val TILE_TEXT = Color(0xFF3F5368)

/** 스트릭 알약 글자 #C2476A */
private val STREAK_INK = Color(0xFFC2476A)

/** `.fchip`·`.fbtn` 안쪽 테두리 #DDE3EA */
private val FCHIP_BORDER = Color(0xFFDDE3EA)

/** `.tile.dash` 안쪽 테두리 #CFD8E3 */
private val DASH_BORDER = Color(0xFFCFD8E3)
