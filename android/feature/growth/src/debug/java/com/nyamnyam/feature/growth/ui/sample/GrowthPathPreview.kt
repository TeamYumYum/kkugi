package com.nyamnyam.feature.growth.ui.sample

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiChip
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.growth.ui.growthhome.AnimatedKkugi
import com.nyamnyam.feature.growth.ui.growthhome.BlockKind
import com.nyamnyam.feature.growth.ui.growthhome.GrowthHomeTexts
import com.nyamnyam.feature.growth.ui.growthhome.GrowthPathBlock
import com.nyamnyam.feature.growth.ui.growthhome.GrowthPathConnector
import com.nyamnyam.feature.growth.ui.growthhome.PathBlock
import com.nyamnyam.feature.growth.ui.growthhome.WorkoutBlockMark
import java.time.LocalDate
import kotlin.math.sin

/** 확정한 한 주 예시. 서버의 운동 날짜를 추측하지 않고 공용 UI를 확인한다. */
@Composable
internal fun GrowthPathPreview(modifier: Modifier = Modifier) {
    var completed by rememberSaveable { mutableStateOf(true) }
    var selectedDay by rememberSaveable { mutableStateOf(4) }
    val days = weeklyPathPreview(completed)
    val colors = KkugiTheme.colors
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("운동한 날의 발판, 목표를 채운 황금 블럭", style = KkugiTheme.typography.t6, fontWeight = FontWeight.Bold)
            Text("10월 19일 – 25일 · 주 3회 목표 예시", style = KkugiTheme.typography.t3, color = colors.fgNeutralMuted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KkugiChip(text = "달성 전 (2/3)", selected = !completed, onClick = { completed = false }, role = Role.RadioButton)
                KkugiChip(text = "달성 후 (3/3)", selected = completed, onClick = { completed = true }, role = Role.RadioButton)
            }
        }
        val scroll = rememberScrollState()
        LaunchedEffect(scroll.maxValue) { scroll.scrollTo(scroll.maxValue / 2) }
        Box(Modifier.fillMaxWidth().background(colors.bgPositiveWeak).horizontalScroll(scroll)) {
            Box(Modifier.width(660.dp).height(300.dp)) {
                days.forEachIndexed { index, block ->
                    val top = previewTop(index)
                    if (index < days.lastIndex) {
                        GrowthPathConnector(
                            endY = previewTop(index + 1) - top,
                            modifier = Modifier.offset(x = (30 + index * 90 + 56).dp, y = top + 3.dp).size(width = 34.dp, height = 40.dp),
                        )
                    }
                    GrowthPathBlock(
                        block = block,
                        onClick = { selectedDay = index },
                        modifier = Modifier.offset(x = (30 + index * 90).dp, y = top),
                    )
                }
                AnimatedKkugi(Modifier.offset(x = (30 + 4 * 90 - 20).dp, y = previewTop(4) - 99.dp).size(width = 96.dp, height = 114.dp))
            }
        }
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(GrowthHomeTexts.blockDescription(days[selectedDay]), style = KkugiTheme.typography.t3)
            Text(
                if (completed) "금요일 운동으로 주간 목표를 채워 황금 운동 블럭이 됐어요." else "월요일과 수요일에 운동했어요. 이번 주 목표까지 한 번 남았어요.",
                style = KkugiTheme.typography.t4,
                fontWeight = FontWeight.Bold,
            )
            Text("날짜를 누르면 식단과 운동 기록을 함께 확인해요. 수요일은 운동을 했지만 식단 목표는 놓친 예시예요.", style = KkugiTheme.typography.t3)
            Text("좌우로 밀어 날짜를 확인해 보세요. 고정된 예시입니다.", style = KkugiTheme.typography.t2, color = colors.fgNeutralMuted)
        }
    }
}

private fun previewTop(index: Int) = 170.dp + 19.dp * sin(index * 0.85).toFloat()

internal fun weeklyPathPreview(completed: Boolean): List<PathBlock> =
    (0..6).map { index ->
        PathBlock(
            date = LocalDate.of(2026, 10, 19).plusDays(index.toLong()),
            kind =
                when (index) {
                    0, 1, 3 -> BlockKind.DONE
                    2 -> BlockKind.MISSED
                    4 -> BlockKind.TODAY
                    else -> BlockKind.UNKNOWN
                },
            workout =
                when {
                    index == 0 || index == 2 -> WorkoutBlockMark.RECORDED
                    index == 4 && completed -> WorkoutBlockMark.WEEKLY_GOAL
                    else -> WorkoutBlockMark.NONE
                },
        )
    }

@Preview(showBackground = true, widthDp = 400)
@Composable
private fun GrowthPathBlockCombinationsPreview() {
    KkugiTheme {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("식단 판정별 운동 기록 조합", style = KkugiTheme.typography.t4, fontWeight = FontWeight.Bold)
            Text("면 색은 식단 판정이고, 덤벨은 운동 기록이에요. 주간 목표를 채운 날만 황금색이에요.", style = KkugiTheme.typography.t3)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BlockKind.entries.forEachIndexed { index, kind ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            when (kind) {
                                BlockKind.DONE -> "달성"
                                BlockKind.MISSED -> "미달성"
                                BlockKind.UNKNOWN -> "판정 없음"
                                BlockKind.TODAY -> "오늘"
                            },
                            style = KkugiTheme.typography.t2,
                        )
                        WorkoutBlockMark.entries.forEach { workout ->
                            GrowthPathBlock(
                                block = PathBlock(LocalDate.of(2026, 10, 19).plusDays(index.toLong()), kind, workout),
                                onClick = {},
                            )
                        }
                    }
                }
            }
        }
    }
}
