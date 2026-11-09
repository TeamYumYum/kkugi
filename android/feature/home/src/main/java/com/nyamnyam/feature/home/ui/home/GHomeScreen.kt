package com.nyamnyam.feature.home.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiSnackbarHost
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GFlame
import com.nyamnyam.designsystem.g.GGridBackground
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GProgressBar
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.home.data.model.HomeDietWeek
import com.nyamnyam.feature.home.data.model.HomeLastMealFood
import java.time.DayOfWeek
import java.time.temporal.TemporalAdjusters

/** H1/H2/E1/E2. Values come from the production HomeViewModel; expansion is restorable. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GHomeScreen(
    uiState: HomeUiState,
    actions: HomeActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onOpenDietStreak: () -> Unit = {},
    onOpenWorkoutStreak: () -> Unit = {},
    onOpenGrowth: () -> Unit = {},
    onLastMeal: (HomeLastMealFood) -> Unit = {},
    onOpenTargetCalorie: (() -> Unit)? = null,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var errorDismissed by rememberSaveable { mutableStateOf(false) }
    val fullError =
        !uiState.isOffline &&
            !uiState.isLoading &&
            uiState.streaks == null &&
            uiState.calorie == null &&
            (uiState.hasError || uiState.calorieError) &&
            !errorDismissed
    Box(modifier.fillMaxSize().background(GTheme.colors.background)) {
        PullToRefreshBox(isRefreshing = uiState.isRefreshing, onRefresh = actions.onRefresh) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
            ) {
                if (fullError) {
                    GHomeError(onRetry = actions.onRetry, onHome = {
                        expanded = false
                        errorDismissed = true
                        actions.onRetry()
                    })
                } else {
                    GHomeScene(uiState, actions, onOpenGrowth)
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(
                                GTheme.colors.background,
                                RoundedCornerShape(topStart = GTheme.radius.sheet, topEnd = GTheme.radius.sheet),
                            ).padding(GTheme.spacing.gutter),
                        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.medium),
                    ) {
                        GButton(
                            if (expanded) "오늘 요약 접기" else "오늘 요약 펼치기",
                            onClick = { expanded = !expanded },
                            modifier = Modifier.fillMaxWidth(),
                            tone = GButtonTone.Outline,
                            leadingIcon = { GIcon("down", null) },
                        )
                        if (uiState.isLoading) GText("기록을 불러오는 중이에요")
                        if (uiState.hasError || uiState.calorieError) {
                            GCallout("일부 기록을 불러오지 못했어요. 확인한 내용만 보여 드려요.")
                            GButton(HomeTexts.RETRY, actions.onRetry)
                        }
                        GHomeCalorie(uiState, onOpenTargetCalorie)
                        uiState.lastMeal?.let { GHomeLastMeal(it, onLastMeal) }
                        if (expanded) {
                            GHomeStreakSummary(uiState, onOpenGrowth, onOpenDietStreak, onOpenWorkoutStreak)
                        }
                        GButton(HomeTexts.REFRESH_ACTION, actions.onRefresh, modifier = Modifier.fillMaxWidth(), tone = GButtonTone.Outline)
                    }
                }
            }
        }
        KkugiSnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun GHomeScene(
    state: HomeUiState,
    actions: HomeActions,
    onOpenGrowth: () -> Unit,
) {
    val jump = remember { Animatable(0f) }
    LaunchedEffect(state.kkugiCheer, state.isOffline) {
        if (state.kkugiCheer > 0 && !state.isOffline) {
            jump.animateTo(-24f, tween(180))
            jump.animateTo(0f, tween(240))
        } else {
            jump.snapTo(0f)
        }
    }
    GGridBackground(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(GTheme.spacing.gutter),
            verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                GText(
                    "꾸기",
                    Modifier
                        .weight(1f)
                        .heightIn(min = GTheme.spacing.touchTarget)
                        .combinedClickable(
                            onClick = {},
                            onLongClickLabel = HomeTexts.DEV_MENU,
                            onLongClick = actions.onOpenDevMenu,
                        ),
                    style = GTheme.typography.appBar,
                )
                state.streaks?.let {
                    GButton(
                        HomeTexts.dietStreakValue(it.dietDays),
                        onOpenGrowth,
                        tone = GButtonTone.Outline,
                        leadingIcon = { GFlame() },
                    )
                }
            }
            if (state.isOffline) {
                GCallout("${HomeTexts.OFFLINE_TITLE}. ${HomeTexts.offlineBanner(state.offlineSince)}")
            }
            val remaining = state.calorie?.remainingKcal
            GText(if (remaining != null && remaining < 0) "오늘 목표보다 더 먹은 칼로리" else "오늘 남은 칼로리")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
                GFlame()
                GText(
                    if (state.calorie != null &&
                        !state.calorie.goalReady
                    ) {
                        HomeTexts.GOAL_CALCULATING
                    } else {
                        "${HomeTexts.remainingValue(remaining)} kcal"
                    },
                    style = GTheme.typography.display,
                )
            }
            Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.BottomCenter) {
                GHomeLandscape(Modifier.fillMaxSize())
                GCharacter(
                    pose = if (state.isOffline) "sleep" else "front",
                    contentDescription = "꾸기",
                    modifier = Modifier.size(GTheme.spacing.characterHero).graphicsLayer { translationY = jump.value },
                )
            }
            GButton(
                HomeTexts.CAPTURE,
                actions.onCapture,
                modifier =
                    Modifier.fillMaxWidth().semantics {
                        if (state.isCaptureUnavailable) stateDescription = HomeTexts.CAPTURE_UNAVAILABLE_STATE
                    },
                containerColor = if (state.isCaptureUnavailable) GTheme.colors.disabled else GTheme.colors.ink,
                leadingIcon = { GIcon("cam", null, tint = GTheme.colors.surface) },
            )
        }
    }
}

/** Decorative landscape from the HTML home scene, without imported debug resources. */
@Composable
private fun GHomeLandscape(modifier: Modifier) {
    val colors = GTheme.colors
    Canvas(modifier) {
        drawOval(
            colors.surface.copy(alpha = .65f),
            Offset(size.width * .04f, size.height * .05f),
            Size(size.width * .3f, size.height * .14f),
        )
        drawOval(
            colors.surface.copy(alpha = .55f),
            Offset(size.width * .65f, size.height * .12f),
            Size(
                size.width * .28f,
                size.height * .12f,
            ),
        )
        drawOval(colors.primarySoft, Offset(-size.width * .3f, size.height * .65f), Size(size.width * 1.6f, size.height * .8f))
        drawOval(colors.surface, Offset(size.width * .2f, size.height * .83f), Size(size.width * .6f, size.height * .4f))
        listOf(.1f, .86f).forEachIndexed { index, x ->
            drawLine(
                colors.muted.copy(alpha = .5f),
                Offset(size.width * x, size.height * .5f),
                Offset(size.width * x, size.height * .8f),
                7.dp.toPx(),
            )
            drawCircle(if (index == 0) colors.pinkSoft else colors.primarySoft, 28.dp.toPx(), Offset(size.width * x, size.height * .46f))
        }
        drawOval(colors.ink.copy(alpha = .12f), Offset(size.width * .35f, size.height * .94f), Size(size.width * .3f, size.height * .05f))
    }
}

@Composable
private fun GHomeCalorie(
    state: HomeUiState,
    onOpenTargetCalorie: (() -> Unit)?,
) {
    // 목표가 있으면 카드를 눌러 Coaching의 목표 칼로리 화면(근거, 직접 정하기)으로 간다(S15P31E101-500). 홈은 읽기만 한다(ADR-0028).
    // 카드가 눌리는 노드라 안쪽 글자가 합쳐지므로 카드가 요약을 직접 읽어 준다(성장 카드와 같다)
    val calorie = state.calorie
    val openable = onOpenTargetCalorie != null && calorie?.goalReady == true && calorie.targetKcal != null
    GCard(
        if (openable && calorie != null) {
            Modifier
                .fillMaxWidth()
                .semantics {
                    role = Role.Button
                    contentDescription = HomeTexts.calorieCardDescription(calorie, state.recalcPending)
                }
        } else {
            Modifier.fillMaxWidth()
        },
        onClick = if (openable) onOpenTargetCalorie else null,
    ) {
        // 눌러서 열 수 있으면 성장 카드처럼 꺾쇠를 보인다(리뷰 U11). 꺾쇠는 장식이라 카드 설명이 대신 읽는다
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            GText("칼로리", Modifier.weight(1f), style = GTheme.typography.section, color = GTheme.colors.primaryInk)
            if (openable) GIcon("chev", null)
        }
        // 안내는 카드를 열 수 있을 때만 보인다. 고르는 곳(목표 칼로리 화면)이 목표가 있을 때만 열리기 때문이다(S15P31E101-577 리뷰 F2)
        if (openable && state.recalcPending) GText(HomeTexts.RECALC_PENDING, color = GTheme.colors.primaryInk)
        if (calorie == null) {
            GText(
                when {
                    state.isLoading -> HomeTexts.CALORIE_LOADING_DESCRIPTION
                    state.isOffline -> HomeTexts.CALORIE_NO_CONNECTION
                    else -> HomeTexts.CALORIE_LOAD_FAILED
                },
            )
        } else if (!calorie.goalReady || calorie.targetKcal == null) {
            GText(HomeTexts.GOAL_CALCULATING)
            GText("${HomeTexts.kcal(calorie.intakeKcal)} kcal 섭취")
        } else {
            GText(
                "${HomeTexts.remainingValue(calorie.remainingKcal)} kcal ${HomeTexts.remainingLabel(calorie.remainingKcal)}",
                style = GTheme.typography.number,
            )
            GText("${HomeTexts.kcal(calorie.targetKcal)} kcal 중 ${HomeTexts.kcal(calorie.intakeKcal)} kcal 섭취")
            GProgressBar(HomeTexts.calorieProgress(calorie))
        }
    }
}

/** 성장 카드를 한 문장으로 읽어 준다. 카드가 눌리는 노드라 안쪽 글자가 합쳐져 따로 읽히지 않기 때문이다(리뷰 F1) */
private fun growthCardDescription(state: HomeUiState): String =
    listOfNotNull(
        "꾸기의 성장",
        state.streaks?.let { "받은 뱃지 ${it.earnedBadgeCount}개" },
        state.streaks?.let { "식단 ${it.dietDays}일 연속" },
        state.workoutWeek?.let { "이번 주 운동 ${it.countedCount} / ${it.targetCount}회" },
        state.streaks?.let { "운동 ${it.workoutWeeks}주 연속" },
        "성장 길 열기",
    ).joinToString(", ")

@Composable
private fun GHomeStreakSummary(
    state: HomeUiState,
    onOpenGrowth: () -> Unit,
    onDiet: () -> Unit,
    onWorkout: () -> Unit,
) {
    // 카드를 누를 수 있게 하면 안쪽 글자가 한 노드로 합쳐진다. 꺾쇠에 설명이 있으면 그것만 읽히고
    // 뱃지 수·운동 값이 묻힌다. 그래서 꺾쇠는 장식으로 두고 카드가 요약을 직접 읽어 준다(리뷰 F1·F2)
    GCard(
        Modifier
            .fillMaxWidth()
            .semantics {
                role = Role.Button
                contentDescription = growthCardDescription(state)
            },
        onClick = onOpenGrowth,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            GText("꾸기의 성장", Modifier.weight(1f), style = GTheme.typography.section)
            GIcon("chev", null)
        }
        state.streaks?.let { GText("받은 뱃지 ${it.earnedBadgeCount}개", style = GTheme.typography.section) }
        GText("식단 기록", style = GTheme.typography.section, color = GTheme.colors.pink)
        state.streaks?.let { GText("${it.dietDays}일 연속", style = GTheme.typography.number) }
        state.dietWeek?.let { GHomeDietDays(it) }
        GButton("식단 스트릭 보기", onDiet, tone = GButtonTone.Outline)
        GText("운동", style = GTheme.typography.section)
        state.workoutWeek?.let { GText("${it.countedCount} / ${it.targetCount}회 이번 주", style = GTheme.typography.number) }
        state.streaks?.let { GText("${it.workoutWeeks}주 연속") }
        GButton("운동 스트릭 보기", onWorkout, tone = GButtonTone.Outline)
    }
    if (state.weeklySummaryError) GText("주간 요약 일부를 불러오지 못했어요. 새로고침으로 다시 확인해 주세요.", color = GTheme.colors.muted)
}

@Composable
private fun GHomeDietDays(week: HomeDietWeek) {
    val monday = week.today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        listOf("월", "화", "수", "목", "금", "토", "일").forEachIndexed { index, label ->
            val date = monday.plusDays(index.toLong())
            val result = week.judgments[date]
            val description =
                when {
                    result == true -> "달성"
                    result == false -> "미달성"
                    date > week.today -> "예정"
                    else -> "판정 없음"
                }
            Column(
                Modifier.semantics(mergeDescendants = true) { contentDescription = "$date $description" },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(GTheme.spacing.xlarge).background(
                        when (result) {
                            true -> GTheme.colors.pink
                            false -> GTheme.colors.pinkSoft
                            null -> GTheme.colors.neutral
                        },
                        CircleShape,
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (result == true) GIcon("check", null, tint = GTheme.colors.surface)
                    if (result == false) GText("×", style = GTheme.typography.caption)
                    if (result == null) GText("·", style = GTheme.typography.caption)
                }
                GText(label, style = GTheme.typography.caption)
            }
        }
    }
}

@Composable
private fun GHomeError(
    onRetry: () -> Unit,
    onHome: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().padding(GTheme.spacing.gutter),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.large),
    ) {
        GCharacter(pose = "f-wow", contentDescription = "놀란 꾸기", modifier = Modifier.size(GTheme.spacing.characterHero))
        GText("잠깐 문제가 생겼어요", style = GTheme.typography.title)
        GText("기록은 그대로 있어요. 잠시 뒤에 다시 시도해 주세요.")
        GButton(HomeTexts.RETRY, onRetry, Modifier.fillMaxWidth())
        GButton("홈으로", onHome, Modifier.fillMaxWidth(), tone = GButtonTone.Outline)
    }
}
