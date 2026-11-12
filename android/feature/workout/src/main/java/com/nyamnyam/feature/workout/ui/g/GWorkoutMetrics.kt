package com.nyamnyam.feature.workout.ui.g

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.gNum
import com.nyamnyam.feature.workout.R
import java.text.NumberFormat
import java.util.Locale

/** 수치 칸 하나. [description]이 있으면 보조기술은 칸 전체를 그 문장으로 읽는다 */
@Immutable
internal data class GWorkoutMetric(
    val label: String,
    val value: String,
    val description: String? = null,
)

/**
 * 시안 W8의 회색 수치 칸(왼쪽 정렬)과 W9의 흰 수치 칸(가운데 정렬). 이름은 작은 회색 글자, 값은 굵은 숫자다.
 * 소모 칼로리는 Q-WORKOUT-12가 정해지지 않아 넣지 않는다(플랜 S15P31E101-644 결정 3·7).
 */
@Composable
internal fun GWorkoutMetrics(
    metrics: List<GWorkoutMetric>,
    modifier: Modifier = Modifier,
    centered: Boolean = false,
    color: Color = GTheme.colors.surface,
    shadow: Boolean = true,
) {
    GCard(
        modifier = modifier.fillMaxWidth(),
        color = color,
        shadow = shadow,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            metrics.forEach { metric ->
                val description = metric.description ?: "${metric.label} ${metric.value}"
                Column(
                    Modifier.weight(1f).clearAndSetSemantics { contentDescription = description },
                    horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
                ) {
                    GText(metric.label, style = GTheme.typography.caption, color = GTheme.colors.muted)
                    GText(
                        metric.value,
                        style =
                            GTheme.typography.body
                                .copy(fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                .gNum(),
                        textAlign = if (centered) TextAlign.Center else null,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** 총 볼륨 칸. 값은 "8,250kg"이고 보조기술에는 무게 운동 기준임을 함께 읽는다(REQ-WORKOUT-23) */
@Composable
internal fun volumeMetric(
    label: String,
    totalVolumeKg: Long,
): GWorkoutMetric {
    val value = stringResource(R.string.workout_volume_value, NumberFormat.getIntegerInstance(Locale.KOREA).format(totalVolumeKg))
    return GWorkoutMetric(label, value, stringResource(R.string.workout_volume_description, value))
}
