package com.nyamnyam.feature.workout.ui.routinelist

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GConfirmDialog
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GIconButton
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.GToastHost
import com.nyamnyam.designsystem.g.GToastState
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.Routine
import com.nyamnyam.feature.workout.ui.routineeditor.DIMMED_ALPHA
import com.nyamnyam.feature.workout.ui.routineeditor.DotsIcon
import com.nyamnyam.feature.workout.ui.routineeditor.LineButton
import com.nyamnyam.feature.workout.ui.routineeditor.RoutineDatesSheet
import com.nyamnyam.feature.workout.ui.routineeditor.deleteMessage
import com.nyamnyam.feature.workout.ui.routineeditor.nextDateLabel
import com.nyamnyam.feature.workout.ui.routineeditor.t4Style
import com.nyamnyam.feature.workout.ui.routineeditor.withObjectParticle
import java.time.LocalDate

/** 내 루틴 화면의 콜백 묶음. 화면은 상태와 이 콜백만 받는다(규칙 screen-no-viewmodel-param) */
class RoutineListActions(
    val onBack: () -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onOpenRoutine: (Long) -> Unit = {},
    val onCreateRoutine: () -> Unit = {},
    /** 카드의 재생 버튼과 메뉴의 "지금 운동 시작". 그 루틴으로 바로 운동을 시작한다(S15P31E101-762) */
    val onStartRoutine: (Long) -> Unit = {},
    val onOpenRecommend: () -> Unit = {},
    val onGoalSelected: (Int) -> Unit = {},
    val onGoalSave: () -> Unit = {},
    val onGoalSheetDismissed: () -> Unit = {},
    val onRecommendPromptAccept: () -> Unit = {},
    val onRecommendPromptDismiss: () -> Unit = {},
    val onOpenMenu: (Long) -> Unit = {},
    val onMenuDismissed: () -> Unit = {},
    val onOpenDates: (Long) -> Unit = {},
    val onDeleteRequested: (Long) -> Unit = {},
    val onDeleteDismissed: () -> Unit = {},
    val onDeleteConfirmed: () -> Unit = {},
    val onToggleDate: (LocalDate) -> Unit = {},
    val onConfirmDates: () -> Unit = {},
    val onDatesDismissed: () -> Unit = {},
)

/**
 * W18 내 루틴. 저장한 루틴 수와 루틴 카드(이름, "5종목 · 17세트", 다음 일정). 오른쪽 위의 번개는 꾸기에게 추천받기, +는 새 루틴 만들기다.
 * 카드를 누르면 메뉴(W19)가 열리고, 맨 위의 "지금 운동 시작"과 날짜에 넣기·고치기·삭제가 그 안에 있다.
 * 카드 오른쪽의 재생 버튼으로도 바로 시작한다. 추천으로 가져온 루틴을 운동 탭에 돌아가지 않고 시작하게 한다(S15P31E101-762, 670의 "운동 탭에서만"을 바꿈).
 * 이 폰에 진행 중인 운동이 있으면 재생 버튼을 숨기고 메뉴의 시작을 막는다.
 * 날짜 고르기는 W22c, 삭제 확인은 W20이다. 목록은 폰 사본이라 오프라인에서도 보이고(D07), 아래로 당겨 서버에서 새로 받는다(D32).
 * 연결이 없으면 메뉴의 동작을 모두 막는다.
 *
 * @param isOnline 기기가 연결돼 있는지. 거짓이면 날짜에 넣기·고치기·삭제를 흐리게 막는다
 * @param toastState 안내 알림. Route가 문구를 넣는다
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GRoutineListScreen(
    uiState: RoutineListUiState,
    actions: RoutineListActions,
    modifier: Modifier = Modifier,
    isOnline: Boolean = true,
    toastState: GToastState? = null,
) {
    val colors = GTheme.colors
    Box(modifier.fillMaxSize().background(colors.background)) {
        Column(Modifier.fillMaxSize()) {
            GAppBar(
                title = stringResource(R.string.routine_list_title),
                onBack = actions.onBack,
                action = { AppBarActions(actions) },
            )
            PullToRefreshBox(
                isRefreshing = uiState.isRefreshing,
                onRefresh = actions.onRefresh,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "header") {
                        GText(
                            stringResource(R.string.w_routine_list_count, uiState.routines.size),
                            style = GTheme.typography.lbl,
                            color = colors.muted,
                        )
                    }
                    when {
                        uiState.isLoading -> item(key = "loading") { Hint(stringResource(R.string.routine_list_loading)) }
                        uiState.routines.isEmpty() ->
                            // "0개"와 만들기 단추만으로 비어 있음이 보인다
                            item(key = "empty") {
                                LineButton(text = stringResource(R.string.routine_create), onClick = actions.onCreateRoutine)
                            }
                        else ->
                            items(uiState.routines, key = { it.id }) { routine ->
                                RoutineCard(
                                    routine = routine,
                                    next = uiState.upcoming[routine.id]?.firstOrNull(),
                                    today = uiState.today,
                                    canStart = !uiState.hasActiveSession,
                                    actions = actions,
                                )
                            }
                    }
                }
            }
        }
        if (toastState != null) {
            // 이 화면에는 탭 바와 아래 단추가 없어 알림을 화면 맨 아래에 둔다. 내비게이션 바 여백은 앱 루트(MainActivity)가 준다
            val gutter = GTheme.spacing.gutter
            GToastHost(
                toastState,
                Modifier.align(Alignment.BottomCenter).padding(start = gutter, end = gutter, bottom = gutter),
            )
        }
    }
    val menuRoutine = uiState.routines.find { it.id == uiState.menuRoutineId }
    if (menuRoutine != null) {
        RoutineMenuSheet(
            routine = menuRoutine,
            next = uiState.upcoming[menuRoutine.id]?.firstOrNull(),
            today = uiState.today,
            isOnline = isOnline,
            canStart = !uiState.hasActiveSession,
            actions = actions,
        )
    }
    val deleteRoutine = uiState.routines.find { it.id == uiState.deleteRoutineId }
    if (deleteRoutine != null) {
        GConfirmDialog(
            title = stringResource(R.string.w_routine_delete_title, deleteRoutine.name.withObjectParticle()),
            message = deleteMessage(uiState.upcoming[deleteRoutine.id].orEmpty()),
            confirmLabel = stringResource(R.string.routine_delete),
            onConfirm = actions.onDeleteConfirmed,
            dismissLabel = stringResource(R.string.routine_delete_cancel),
            onDismiss = actions.onDeleteDismissed,
            confirmTone = GButtonTone.Danger,
        )
    }
    uiState.dates?.let { dates ->
        RoutineDatesSheet(
            state = dates,
            onToggle = actions.onToggleDate,
            onConfirm = actions.onConfirmDates,
            onDismiss = actions.onDatesDismissed,
        )
    }
    uiState.goalSheet?.let { sheet ->
        WeeklyGoalSheet(
            sheet = sheet,
            onSelect = actions.onGoalSelected,
            onSave = actions.onGoalSave,
            onDismiss = actions.onGoalSheetDismissed,
        )
    }
    uiState.recommendPrompt?.let { times ->
        GSheet(onDismiss = actions.onRecommendPromptDismiss, title = stringResource(R.string.routine_recommend_prompt_title, times)) {
            GText(stringResource(R.string.routine_recommend_prompt_body), color = GTheme.colors.muted)
            Row(horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
                GButton(
                    stringResource(R.string.routine_recommend_prompt_later),
                    actions.onRecommendPromptDismiss,
                    Modifier.weight(1f),
                    tone = GButtonTone.Neutral,
                )
                GButton(stringResource(R.string.routine_recommend_prompt_accept), actions.onRecommendPromptAccept, Modifier.weight(1f))
            }
        }
    }
}

/**
 * 앱 바 오른쪽: 번개(꾸기에게 추천받기, 다른 화면의 AI 추천과 같은 아이콘)와 +(새 루틴 만들기). 글자 없이 아이콘만 둔다.
 * 누르는 영역은 너비 48, 높이는 앱 바 높이다. 높이를 48로 키우면 앱 바가 다른 화면보다 높아진다.
 * 아이콘이 원래 자리(오른쪽 여백 끝)에 보이도록 늘어난 너비만큼 오른쪽으로 민다
 */
@Composable
private fun AppBarActions(actions: RoutineListActions) {
    val touch = Modifier.size(width = APP_BAR_TOUCH, height = GTheme.spacing.appBarHeight)
    Row(
        Modifier.offset(x = (APP_BAR_TOUCH - GTheme.spacing.icon) / 2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GIconButton(
            name = "bolt",
            contentDescription = stringResource(R.string.routine_recommend_open),
            onClick = actions.onOpenRecommend,
            modifier = touch,
            tint = GTheme.colors.primaryInk,
        )
        GIconButton(
            name = "plus",
            contentDescription = stringResource(R.string.routine_create),
            onClick = actions.onCreateRoutine,
            modifier = touch,
        )
    }
}

private val APP_BAR_TOUCH = 48.dp

/**
 * 루틴 카드: 안쪽 12·10·12·14, 이름 15px 700, "5종목 · 17세트", 다음 일정(오늘이면 진한 파랑 600).
 * 카드 전체가 메뉴(W19)를 연다
 */
@Composable
private fun RoutineCard(
    routine: Routine,
    next: LocalDate?,
    today: LocalDate?,
    canStart: Boolean,
    actions: RoutineListActions,
) {
    val colors = GTheme.colors
    GCard(
        Modifier.fillMaxWidth(),
        onClick = { actions.onOpenMenu(routine.id) },
        contentPadding = PaddingValues(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                GText(routine.name, style = GTheme.typography.body.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                GText(summaryText(routine), style = t4Style().copy(fontSize = 12.sp), color = colors.muted)
                val isToday = next != null && next == today
                GText(
                    if (next == null || today == null) {
                        stringResource(R.string.w_routine_next_none)
                    } else {
                        stringResource(R.string.w_routine_next, nextDateLabel(next, today))
                    },
                    Modifier.padding(top = 2.dp),
                    style = t4Style().copy(fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Normal),
                    color = if (isToday) colors.primaryInk else colors.muted,
                )
            }
            // 재생 버튼만 따로 눌러 바로 시작한다. 진행 중인 운동이 있으면 숨긴다(S15P31E101-762)
            if (canStart) {
                val startLabel = stringResource(R.string.w_routine_start_description, routine.name)
                // 동그라미는 36dp로 보이고, 누르는 영역은 접근성 기준 48dp다
                Box(
                    Modifier
                        .size(START_TOUCH_SIZE)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClickLabel = startLabel) { actions.onStartRoutine(routine.id) }
                        .semantics { contentDescription = startLabel },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(START_BUTTON_SIZE).background(colors.primary, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        GIcon("play", null, tint = colors.surface, size = 16.dp)
                    }
                }
            }
            // 카드 전체가 메뉴를 연다. ⋯는 따로 누르는 곳이 아니라 "누르면 더 있다"는 표시다
            Box(Modifier.size(30.dp).background(colors.neutral, CircleShape), contentAlignment = Alignment.Center) {
                Icon(
                    DotsIcon,
                    stringResource(R.string.w_routine_menu_description, routine.name),
                    Modifier.size(16.dp),
                    tint = colors.subtleText,
                )
            }
        }
    }
}

@Composable
private fun summaryText(routine: Routine): String =
    stringResource(R.string.w_routine_list_summary, routine.exercises.size, routine.exercises.sumOf { it.targets.size })

/**
 * W19 루틴 메뉴. 제목(17px 700)과 "4종목 · 14세트 · 다음 일정 10월 30일(금)".
 * 맨 위에 "지금 운동 시작"(S15P31E101-762), 회색 카드 안에 날짜에 넣기·고치기, 떨어뜨린 빨간 "루틴 삭제"를 둔다.
 * 연결이 없으면 모두 흐리게 "연결되면 쓸 수 있어요"를 붙인다(REQ-WORKOUT-02)
 */
@Composable
private fun RoutineMenuSheet(
    routine: Routine,
    next: LocalDate?,
    today: LocalDate?,
    isOnline: Boolean,
    canStart: Boolean,
    actions: RoutineListActions,
) {
    val colors = GTheme.colors
    GSheet(onDismiss = actions.onMenuDismissed) {
        Column {
            GText(routine.name, style = GTheme.typography.section.copy(fontSize = 17.sp))
            GText(
                if (next != null && today != null) {
                    stringResource(R.string.w_routine_menu_summary, summaryText(routine), nextDateLabel(next, today))
                } else {
                    summaryText(routine)
                },
                style = t4Style(),
                color = colors.muted,
            )
        }
        // 맨 위의 바로 시작. 운동 기록은 연결 없이도 되므로 오프라인에서도 막지 않는다(ADR-0014).
        // 이 폰에 진행 중인 운동이 있으면 막고 이유를 알린다(S15P31E101-762)
        if (canStart) {
            GButton(
                stringResource(R.string.w_routine_start),
                onClick = { actions.onStartRoutine(routine.id) },
                modifier = Modifier.fillMaxWidth(),
                tone = GButtonTone.Primary,
                leadingIcon = { GIcon("play", null, tint = colors.surface, size = 14.dp) },
            )
        } else {
            GButton(
                stringResource(R.string.w_routine_start_blocked),
                onClick = {},
                modifier = Modifier.fillMaxWidth(),
                enabled = false,
                tone = GButtonTone.Primary,
            )
            GText(
                stringResource(R.string.w_routine_start_blocked_hint),
                Modifier.fillMaxWidth(),
                style = t4Style(),
                color = colors.muted,
                textAlign = TextAlign.Center,
            )
        }
        val offline = if (isOnline) null else stringResource(R.string.w_routine_menu_offline)
        MenuCard {
            MenuRow(
                icon = { GIcon("cal", null, tint = colors.primaryInk, size = 16.dp) },
                title = stringResource(R.string.w_routine_menu_dates),
                subtitle = offline,
                divided = false,
                enabled = isOnline,
                onClick = { actions.onOpenDates(routine.id) },
            )
            MenuRow(
                icon = { GIcon("edit", null, tint = colors.primaryInk, size = 16.dp) },
                title = stringResource(R.string.w_routine_menu_edit),
                subtitle = offline,
                divided = true,
                enabled = isOnline,
                onClick = {
                    actions.onMenuDismissed()
                    actions.onOpenRoutine(routine.id)
                },
            )
        }
        MenuCard {
            MenuRow(
                icon = { GIcon("trash", null, tint = colors.danger, size = 16.dp) },
                iconBackground = Color(0xFFFDECEC),
                title = stringResource(R.string.w_routine_menu_delete),
                titleColor = colors.danger,
                subtitle = offline,
                divided = false,
                enabled = isOnline,
                onClick = { actions.onDeleteRequested(routine.id) },
            )
        }
    }
}

/** `.card.gl`에 `box-shadow:none;background:#F5F7FA` */
@Composable
private fun MenuCard(content: @Composable () -> Unit) {
    GCard(
        Modifier.fillMaxWidth(),
        color = GTheme.colors.background,
        contentPadding = PaddingValues(horizontal = 14.dp),
        verticalSpacing = 0.dp,
        shadow = false,
    ) { content() }
}

/** `.gl .it`: 안쪽 11·0, 최소 44, 간격 10, 30 둥근 사각 아이콘(`icoBox`), 14px 700 제목과 흐린 설명, 꺾쇠 */
@Composable
private fun MenuRow(
    icon: @Composable () -> Unit,
    title: String,
    subtitle: String?,
    divided: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    iconBackground: Color = GTheme.colors.primarySoft,
    titleColor: Color = GTheme.colors.text,
) {
    val colors = GTheme.colors
    val line = colors.line
    Row(
        Modifier
            .fillMaxWidth()
            .drawBehind { if (divided) drawRect(line, Offset.Zero, Size(size.width, 1.dp.toPx())) }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(vertical = 11.dp)
            .then(if (enabled) Modifier else Modifier.alpha(DIMMED_ALPHA)),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(30.dp).background(iconBackground, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) { icon() }
        Column(Modifier.weight(1f)) {
            GText(title, style = GTheme.typography.option.copy(fontWeight = FontWeight.Bold), color = titleColor)
            if (subtitle != null) GText(subtitle, style = t4Style(), color = colors.muted)
        }
        GIcon("chev", null, tint = colors.disabled, size = 13.dp)
    }
}

@Composable
private fun Hint(text: String) {
    GText(
        text,
        Modifier.fillMaxWidth().padding(vertical = 24.dp),
        style = GTheme.typography.body,
        color = GTheme.colors.muted,
        textAlign = TextAlign.Center,
    )
}

/** 카드의 재생 버튼 지름. 메뉴 표시(30)보다 크게 두어 먼저 눈에 띄게 한다 */
private val START_BUTTON_SIZE = 36.dp

/** 재생 버튼을 누르는 영역. 접근성 최소 터치 크기다 */
private val START_TOUCH_SIZE = 48.dp
