package com.nyamnyam.feature.home.ui.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.nyamnyam.core.designsystem.KkugiColorTokens
import com.nyamnyam.core.workout.TodayWorkout
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/**
 * 폰 홈 화면의 꾸기 위젯(REQ-HOME-07, ADR-0032). 보기와 앱 바로가기만 한다. 크기별 구성과 값은 docs/design-system.md 6.5를 따른다.
 * 그릴 때마다 [HomeWidgetStateLoader]로 상태를 만들고, 위젯의 실제 높이와 시스템 글자 배율로 배치 단계를 고른다([HomeWidgetLayoutPolicy]).
 */
class KkugiHomeWidget : GlanceAppWidget() {
    /** 실제 크기를 받아 높이로 배치 단계를 고른다 */
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        val entryPoint = EntryPointAccessors.fromApplication(context.applicationContext, HomeWidgetEntryPoint::class.java)
        // 그릴 때마다 다음 한국 자정 알람을 다시 건다. 위젯이 있는 동안만 알람이 있고, 재부팅 뒤 첫 그리기가 알람을 되살린다(S15P31E101-456 D3·D6)
        entryPoint.homeWidgetMidnightScheduler().schedule()
        val displayState = entryPoint.homeWidgetDisplayState()
        val initialState = displayState.refresh()
        val fontScale = context.resources.configuration.fontScale
        provideContent {
            val state by displayState.state.collectAsState(initial = initialState)
            HomeWidgetContent(
                state = state ?: initialState,
                fontScale = fontScale,
                openHome = actionStartActivity(launchIntent(context, HomeWidgetDestination.HOME)),
                openMealPhoto = actionStartActivity(launchIntent(context, HomeWidgetDestination.MEAL_PHOTO)),
                openWorkout = { workout -> actionStartActivity(launchIntent(context, HomeWidgetDestination.forWorkout(workout))) },
            )
        }
    }

    /**
     * 앱의 시작 액티비티를 여는 Intent. 목적지 이름만 싣는다(D10). 목적지마다 data를 달리해 두 Intent가 하나로 합쳐지지 않게 한다.
     * 앱이 이미 떠 있으면 같은 작업을 앞으로 가져온다
     */
    private fun launchIntent(
        context: Context,
        destination: String,
    ): Intent {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: Intent()
        return launch.apply {
            setPackage(context.packageName)
            data = Uri.parse("kkugi-widget://$destination")
            putExtra(HomeWidgetDestination.EXTRA, destination)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
    }
}

/** 런처가 위젯을 추가·갱신할 때 부르는 수신기. 매니페스트에 등록한다 */
class KkugiHomeWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = KkugiHomeWidget()

    /** 마지막 위젯이 빠지면 자정 알람을 취소한다(S15P31E101-456 D3) */
    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        EntryPointAccessors
            .fromApplication(context.applicationContext, HomeWidgetEntryPoint::class.java)
            .homeWidgetMidnightScheduler()
            .cancel()
    }
}

/** 위젯과 수신기는 Hilt가 만들지 않으므로 진입점으로 상태 로더, 자정 알람, 자정 처리를 꺼낸다 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface HomeWidgetEntryPoint {
    fun homeWidgetDisplayState(): HomeWidgetDisplayState

    fun homeWidgetMidnightScheduler(): HomeWidgetMidnightScheduler

    fun homeWidgetMidnightHandler(): HomeWidgetMidnightHandler
}

/** 4×2로 볼 최소 폭(dp). 이보다 좁으면 2×2 구성으로 그린다 */
private const val WIDE_MIN_WIDTH_DP = 250f

private object WidgetColors {
    val background = color(KkugiColorTokens.BG_LAYER_DEFAULT)
    val neutral = color(KkugiColorTokens.FG_NEUTRAL)
    val muted = color(KkugiColorTokens.FG_NEUTRAL_MUTED)
    val brand = color(KkugiColorTokens.FG_BRAND_CONTRAST)
    val positive = color(KkugiColorTokens.FG_POSITIVE)
    val informative = color(KkugiColorTokens.FG_INFORMATIVE)
    val warning = color(KkugiColorTokens.FG_WARNING)
    val warningWeak = color(KkugiColorTokens.BG_WARNING_WEAK)
    val track = color(KkugiColorTokens.BG_NEUTRAL_WEAK)
    val bar = color(KkugiColorTokens.BG_BRAND_SOLID)
    val barOver = color(KkugiColorTokens.BG_CRITICAL_SOLID)
    val button = color(KkugiColorTokens.BG_BRAND_SOLID_BUTTON)
    val onButton = color(KkugiColorTokens.STATIC_WHITE)
    val divider = color(KkugiColorTokens.STROKE_NEUTRAL_WEAK)

    private fun color(argb: Long) = Color(argb.toInt())
}

@Composable
private fun HomeWidgetContent(
    state: HomeWidgetState,
    fontScale: Float,
    openHome: Action,
    openMealPhoto: Action,
    openWorkout: (TodayWorkout?) -> Action,
) {
    val size = LocalSize.current
    val tier = HomeWidgetLayoutPolicy.tierOf(heightDp = size.height.value, fontScale = fontScale)
    val wide = size.width.value >= WIDE_MIN_WIDTH_DP
    Box(
        modifier =
            GlanceModifier
                .fillMaxSize()
                .background(WidgetColors.background)
                .cornerRadius(24.dp)
                .padding(horizontal = 14.dp, vertical = if (tier == HomeWidgetTier.MINIMAL) 4.dp else 12.dp)
                .clickable(openHome)
                .semantics { contentDescription = HomeWidgetTexts.description(state) },
        contentAlignment = Alignment.CenterStart,
    ) {
        when (state) {
            HomeWidgetState.SignedOut -> Message(HomeWidgetTexts.SIGNED_OUT, HomeWidgetTexts.SIGNED_OUT_SUB, tier)
            HomeWidgetState.NeedsOnboarding -> Message(HomeWidgetTexts.NEEDS_ONBOARDING, HomeWidgetTexts.NEEDS_ONBOARDING_SUB, tier)
            HomeWidgetState.NoData -> Message(HomeWidgetTexts.NO_DATA, HomeWidgetTexts.NO_DATA_SUB, tier)
            is HomeWidgetState.Content ->
                if (wide) {
                    WideContent(state, tier, fontScale, openMealPhoto, openWorkout(state.workout))
                } else {
                    SmallContent(state, tier, fontScale)
                }
        }
    }
}

@Composable
private fun Message(
    title: String,
    sub: String,
    tier: HomeWidgetTier,
) {
    Column {
        Text(text = title, style = textStyle(15, WidgetColors.neutral, bold = true), maxLines = 3)
        if (tier != HomeWidgetTier.MINIMAL) {
            Spacer(GlanceModifier.height(4.dp))
            Text(text = sub, style = textStyle(12, WidgetColors.muted), maxLines = 2)
        }
    }
}

/** 2×2: 남은 칼로리, 막대, 스트릭 한 줄 */
@Composable
private fun SmallContent(
    state: HomeWidgetState.Content,
    tier: HomeWidgetTier,
    fontScale: Float,
) {
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        CalorieBlock(state, tier, fontScale, numberSp = 26)
        if (tier != HomeWidgetTier.MINIMAL) {
            Spacer(GlanceModifier.height(6.dp))
            Text(
                text = HomeWidgetTexts.streakLine(state.dietDays, state.workoutWeeks),
                style = textStyle(13, WidgetColors.neutral),
                maxLines = 1,
            )
        }
    }
}

/** 4×2: 왼쪽 식사 칸, 오른쪽 운동 칸 */
@Composable
private fun WideContent(
    state: HomeWidgetState.Content,
    tier: HomeWidgetTier,
    fontScale: Float,
    openMealPhoto: Action,
    openWorkout: Action,
) {
    Row(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = GlanceModifier.defaultWeight()) {
            CalorieBlock(state, tier, fontScale, numberSp = 28)
            if (tier == HomeWidgetTier.FULL) {
                Spacer(GlanceModifier.height(4.dp))
                Row {
                    Text(text = "${HomeWidgetTexts.DIET_STREAK_LABEL} ", style = textStyle(13, WidgetColors.neutral), maxLines = 1)
                    Text(
                        text = HomeWidgetTexts.dietStreak(state.dietDays),
                        style = textStyle(13, WidgetColors.positive, bold = true),
                        maxLines = 1,
                    )
                }
            }
            Spacer(GlanceModifier.height(6.dp))
            MealButton(openMealPhoto)
        }
        Spacer(GlanceModifier.width(14.dp))
        Box(modifier = GlanceModifier.width(1.dp).fillMaxHeight().background(WidgetColors.divider)) {}
        Spacer(GlanceModifier.width(14.dp))
        // 운동 칸 전체가 운동 화면 바로가기다(S15P31E101-449 D7). 칸 밖은 위젯 전체의 동작(앱 홈)이다
        Column(
            modifier =
                GlanceModifier
                    .defaultWeight()
                    .fillMaxHeight()
                    .clickable(openWorkout)
                    .semantics { contentDescription = workoutDescription(state) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val workout = state.workout
            if (workout == null) StreakOnly(state.workoutWeeks, tier) else TodayWorkoutBlock(workout, state.workoutWeeks, tier)
        }
    }
}

private fun workoutDescription(state: HomeWidgetState.Content): String =
    state.workout?.let(HomeWidgetTexts::workoutDescription) ?: HomeWidgetTexts.workoutStreakLine(state.workoutWeeks)

/** 오늘 운동을 읽지 못했을 때의 운동 칸. 448과 같이 운동 스트릭만 보인다 */
@Composable
private fun StreakOnly(
    workoutWeeks: Int,
    tier: HomeWidgetTier,
) {
    if (tier != HomeWidgetTier.MINIMAL) {
        Text(text = HomeWidgetTexts.WORKOUT_LABEL, style = textStyle(12, WidgetColors.muted), maxLines = 1)
        Spacer(GlanceModifier.height(2.dp))
    }
    Text(
        text = HomeWidgetTexts.workoutStreak(workoutWeeks),
        style = textStyle(20, WidgetColors.informative, bold = true),
        maxLines = 1,
    )
    if (tier != HomeWidgetTier.MINIMAL) {
        Text(text = HomeWidgetTexts.WORKOUT_STREAK_LABEL, style = textStyle(13, WidgetColors.neutral), maxLines = 1)
    }
}

/**
 * 칸 이름, 운동 이름(16sp Bold, 한 줄), 아랫줄(S15P31E101-449 D6). 아랫줄은 진행 중이면 세트 진행, 마쳤으면 완료, 그 밖에는 운동 스트릭이다.
 * 축소 단계는 스트릭 줄만 빼고, 최소 단계는 운동 이름만 남긴다(docs/design-system.md 6.5)
 */
@Composable
private fun TodayWorkoutBlock(
    workout: TodayWorkout,
    workoutWeeks: Int,
    tier: HomeWidgetTier,
) {
    if (tier != HomeWidgetTier.MINIMAL) {
        Text(text = HomeWidgetTexts.workoutLabel(workout), style = textStyle(12, WidgetColors.muted), maxLines = 1)
        Spacer(GlanceModifier.height(2.dp))
    }
    val titleColor = if (workout == TodayWorkout.None) WidgetColors.muted else WidgetColors.neutral
    Text(text = HomeWidgetTexts.workoutTitle(workout), style = textStyle(16, titleColor, bold = true), maxLines = 1)
    if (tier == HomeWidgetTier.MINIMAL) return
    when (workout) {
        is TodayWorkout.InProgress -> {
            Spacer(GlanceModifier.height(2.dp))
            Text(
                text = HomeWidgetTexts.setProgress(workout.completedSets, workout.plannedSets),
                style = textStyle(13, WidgetColors.informative, bold = true),
                maxLines = 1,
            )
        }
        is TodayWorkout.Done -> {
            Spacer(GlanceModifier.height(2.dp))
            Text(text = HomeWidgetTexts.WORKOUT_DONE, style = textStyle(13, WidgetColors.positive, bold = true), maxLines = 1)
        }
        is TodayWorkout.Planned, TodayWorkout.None ->
            if (tier == HomeWidgetTier.FULL) {
                Spacer(GlanceModifier.height(2.dp))
                Row {
                    Text(text = "${HomeWidgetTexts.WORKOUT_STREAK_LABEL} ", style = textStyle(13, WidgetColors.neutral), maxLines = 1)
                    Text(
                        text = HomeWidgetTexts.workoutStreak(workoutWeeks),
                        style = textStyle(13, WidgetColors.informative, bold = true),
                        maxLines = 1,
                    )
                }
            }
    }
}

/** 칸 이름(오래된 값이면 기준 시각), 칼로리 숫자, 막대. 단계가 낮으면 칸 이름과 막대를 뺀다 */
@Composable
private fun CalorieBlock(
    state: HomeWidgetState.Content,
    tier: HomeWidgetTier,
    fontScale: Float,
    numberSp: Int,
) {
    val calorie = state.calorie
    val displayedNumberSp = HomeWidgetLayoutPolicy.numberSp(tier, fontScale, numberSp)
    if (tier != HomeWidgetTier.MINIMAL || state.staleAt != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (tier != HomeWidgetTier.MINIMAL) {
                Text(text = HomeWidgetTexts.calorieLabel(calorie), style = textStyle(12, WidgetColors.muted), maxLines = 1)
            }
            state.staleAt?.let { time ->
                Spacer(GlanceModifier.width(6.dp))
                Text(
                    text = HomeWidgetTexts.staleLabel(time),
                    style = textStyle(12, WidgetColors.warning),
                    maxLines = 1,
                    modifier = GlanceModifier.background(WidgetColors.warningWeak).cornerRadius(8.dp).padding(horizontal = 6.dp),
                )
            }
        }
        Spacer(GlanceModifier.height(2.dp))
    }
    when (calorie) {
        is CalorieView.Remaining -> {
            KcalNumber(HomeWidgetTexts.kcal(calorie.kcal), WidgetColors.neutral, displayedNumberSp)
            if (tier == HomeWidgetTier.FULL) Bar(calorie.progress, WidgetColors.bar)
        }
        is CalorieView.Over -> {
            KcalNumber(HomeWidgetTexts.kcal(calorie.kcal), WidgetColors.brand, displayedNumberSp)
            if (tier == HomeWidgetTier.FULL) Bar(1f, WidgetColors.barOver)
        }
        CalorieView.Calculating ->
            Text(
                text = HomeWidgetTexts.CALCULATING,
                style = textStyle(18, WidgetColors.neutral, bold = true),
                maxLines = 1,
            )
        CalorieView.Unavailable -> Text(text = HomeWidgetTexts.CALORIE_UNAVAILABLE, style = textStyle(13, WidgetColors.muted), maxLines = 2)
    }
}

@Composable
private fun KcalNumber(
    value: String,
    color: Color,
    numberSp: Int,
) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(text = value, style = textStyle(numberSp, color, bold = true), maxLines = 1)
        Text(text = HomeWidgetTexts.KCAL, style = textStyle(13, color, bold = true), maxLines = 1)
    }
}

@Composable
private fun Bar(
    progress: Float,
    color: Color,
) {
    Spacer(GlanceModifier.height(4.dp))
    LinearProgressIndicator(
        progress = progress.coerceIn(0f, 1f),
        modifier = GlanceModifier.fillMaxWidth().height(6.dp),
        color = ColorProvider(color),
        backgroundColor = ColorProvider(WidgetColors.track),
    )
}

/** 높이 40dp 버튼. 버튼 밖을 누르면 위젯 전체의 동작(앱 홈)이 실행된다(docs/design-system.md 6.5) */
@Composable
private fun MealButton(openMealPhoto: Action) {
    Box(
        modifier =
            GlanceModifier
                .height(40.dp)
                .background(WidgetColors.button)
                .cornerRadius(20.dp)
                .padding(horizontal = 14.dp)
                .clickable(openMealPhoto)
                .semantics { contentDescription = HomeWidgetTexts.MEAL_CAPTURE },
        contentAlignment = Alignment.Center,
    ) {
        Text(text = HomeWidgetTexts.MEAL_CAPTURE, style = textStyle(13, WidgetColors.onButton, bold = true), maxLines = 1)
    }
}

private fun textStyle(
    sp: Int,
    color: Color,
    bold: Boolean = false,
): TextStyle =
    TextStyle(
        color = ColorProvider(color),
        fontSize = sp.sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
    )
