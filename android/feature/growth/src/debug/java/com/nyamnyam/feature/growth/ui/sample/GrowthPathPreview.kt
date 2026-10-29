package com.nyamnyam.feature.growth.ui.sample

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiChip
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.growth.ui.growthhome.AnimatedKkugi
import com.nyamnyam.feature.growth.ui.growthhome.BlockKind
import java.time.LocalDate

/** 월·수·금 운동 예시를 그리는 debug 시안. 실제 서버의 판정이나 기록으로 사용하지 않는다. */
@Composable
internal fun GrowthPathPreview(modifier: Modifier = Modifier) {
    var completed by rememberSaveable { mutableStateOf(true) }
    val colors = KkugiTheme.colors
    val days = weeklyPathPreview(completed)
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("식단은 블럭, 운동은 덤벨", style = KkugiTheme.typography.t6, fontWeight = FontWeight.Bold)
            Text("주 3회 목표 · 월·수·금 운동 예시", style = KkugiTheme.typography.t3, color = colors.fgNeutralMuted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KkugiChip(text = "달성 전 (2/3)", selected = !completed, onClick = { completed = false }, role = Role.RadioButton)
                KkugiChip(text = "달성 후 (3/3)", selected = completed, onClick = { completed = true }, role = Role.RadioButton)
            }
        }
        val scroll = rememberScrollState()
        LaunchedEffect(scroll.maxValue) { scroll.scrollTo(scroll.maxValue / 2) }
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(colors.bgPositiveWeak)
                    .horizontalScroll(scroll)
                    .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.Top,
        ) {
            days.forEachIndexed { index, day ->
                PreviewBlock(day)
                if (index < days.lastIndex) {
                    Text(
                        "···",
                        modifier = Modifier.padding(top = 190.dp).width(24.dp).clearAndSetSemantics { contentDescription = "블럭 사이 점 연결" },
                        color = colors.fgNeutralSubtle,
                        style = KkugiTheme.typography.t5,
                    )
                }
            }
        }
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                if (completed) "금요일 운동으로 주간 목표 달성 → 그날 황금 덤벨" else "월요일·수요일 운동 기록 → 일반 덤벨",
                style = KkugiTheme.typography.t4,
                fontWeight = FontWeight.Bold,
            )
            Text("식단 달성은 주황 블럭, 미달성은 희미한 ×로 표시해요. 판정이 없는 날에는 ×를 넣지 않아요.", style = KkugiTheme.typography.t3)
            Text("좌우로 밀어 날짜를 확인해 보세요. 이 화면은 모양을 확인하는 샘플이에요.", style = KkugiTheme.typography.t2, color = colors.fgNeutralMuted)
        }
    }
}

@Composable
private fun PreviewBlock(day: PreviewPathDay) {
    val colors = KkugiTheme.colors
    val top =
        when (day.meal) {
            BlockKind.DONE -> colors.bgBrandSolid
            BlockKind.TODAY -> colors.bgBrandWeak
            else -> colors.bgNeutralWeak
        }
    val mealLabel =
        when (day.meal) {
            BlockKind.DONE -> "식단 달성"
            BlockKind.MISSED -> "식단 미달성"
            BlockKind.TODAY -> "식단 판정 전"
            BlockKind.UNKNOWN -> "식단 판정 없음"
        }
    val workoutLabel =
        when (day.workout) {
            PreviewWorkoutMark.NONE -> "운동 표시 없음"
            PreviewWorkoutMark.RECORDED -> "일반 덤벨, 운동 기록"
            PreviewWorkoutMark.WEEKLY_GOAL -> "황금 덤벨, 주간 운동 목표 달성"
        }
    val label = "${day.date.monthValue}/${day.date.dayOfMonth} ${day.weekday}"
    Column(
        modifier = Modifier.width(72.dp).clearAndSetSemantics { contentDescription = "$label, $mealLabel, $workoutLabel" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(width = 72.dp, height = 244.dp)) {
            if (day.meal == BlockKind.TODAY) {
                AnimatedKkugi(Modifier.offset(x = (-10).dp, y = 90.dp).size(width = 92.dp, height = 118.dp))
            }
            Canvas(Modifier.offset(x = 8.dp, y = 200.dp).size(width = 56.dp, height = 44.dp)) {
                val face = Size(size.width, size.height - 8.dp.toPx())
                drawOval(top.copy(alpha = 0.65f), topLeft = Offset(0f, 8.dp.toPx()), size = face)
                drawOval(top, size = face)
                if (day.meal == BlockKind.UNKNOWN) drawOval(colors.strokeNeutralWeak, size = face, style = Stroke(1.dp.toPx()))
            }
            when (day.meal) {
                BlockKind.DONE ->
                    KkugiIcon(
                        icon = KkugiIcons.checkmarkFat,
                        contentDescription = null,
                        tint = colors.staticWhite,
                        modifier = Modifier.offset(x = 26.dp, y = 208.dp),
                        size = 20.dp,
                    )
                BlockKind.MISSED ->
                    KkugiIcon(
                        icon = KkugiIcons.xmark,
                        contentDescription = null,
                        tint = colors.fgNeutralSubtle.copy(alpha = 0.4f),
                        modifier = Modifier.offset(x = 26.dp, y = 208.dp),
                        size = 20.dp,
                    )
                else -> Unit
            }
            if (day.workout != PreviewWorkoutMark.NONE) {
                val gold = day.workout == PreviewWorkoutMark.WEEKLY_GOAL
                Column(Modifier.offset(x = 42.dp, y = 153.dp), horizontalAlignment = Alignment.Start) {
                    KkugiIcon(
                        icon = if (gold) KkugiIcons.dumbbellFill else KkugiIcons.dumbbell,
                        contentDescription = null,
                        size = if (gold) 30.dp else 26.dp,
                        tint = if (gold) Color(0xFFB77900) else colors.fgNeutral,
                    )
                    Spacer(
                        Modifier
                            .width(
                                2.dp,
                            ).height(if (gold) 22.dp else 26.dp)
                            .background(if (gold) Color(0xFFB77900) else colors.fgNeutralSubtle),
                    )
                }
            }
        }
        Text(
            label,
            modifier = Modifier.padding(top = 8.dp, bottom = 18.dp),
            style = KkugiTheme.typography.t2,
            color = colors.fgNeutralMuted,
        )
    }
}

internal enum class PreviewWorkoutMark { NONE, RECORDED, WEEKLY_GOAL }

internal data class PreviewPathDay(
    val date: LocalDate,
    val weekday: String,
    val meal: BlockKind,
    val workout: PreviewWorkoutMark,
)

internal fun weeklyPathPreview(completed: Boolean): List<PreviewPathDay> {
    val monday = LocalDate.of(2026, 10, 19)
    val labels = listOf("월", "화", "수", "목", "금", "토", "일")
    return labels.mapIndexed { index, label ->
        PreviewPathDay(
            date = monday.plusDays(index.toLong()),
            weekday = label,
            meal =
                when (index) {
                    0, 1, 3 -> BlockKind.DONE
                    2 -> BlockKind.MISSED
                    4 -> BlockKind.TODAY
                    else -> BlockKind.UNKNOWN
                },
            workout =
                when {
                    index == 0 || index == 2 -> PreviewWorkoutMark.RECORDED
                    index == 4 && completed -> PreviewWorkoutMark.WEEKLY_GOAL
                    else -> PreviewWorkoutMark.NONE
                },
        )
    }
}
