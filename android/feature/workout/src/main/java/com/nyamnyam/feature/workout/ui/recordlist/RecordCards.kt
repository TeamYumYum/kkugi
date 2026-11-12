package com.nyamnyam.feature.workout.ui.recordlist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.gNum
import java.text.NumberFormat
import java.util.Locale

/** 수치 칸 하나. [weight]는 시안의 grid 비율이다(`1fr 1.15fr 1fr`) */
internal data class RecordStat(
    val label: String,
    val value: String,
    val weight: Float = 1f,
    val description: String? = null,
)

/**
 * 시안 `stat3`(W8′)과 `sumCard`(W9′): 이름 11.5px 회색, 값 15px 굵은 숫자를 칸마다 두고 아래에 10.5px 설명을 둔다.
 * W8′은 그림자 없는 #F5F7FA 바탕, W9′은 흰 카드다
 */
@Composable
internal fun RecordStatCard(
    stats: List<RecordStat>,
    caption: String?,
    modifier: Modifier = Modifier,
    color: Color = GTheme.colors.surface,
    shadow: Boolean = true,
) {
    GCard(
        modifier = modifier.fillMaxWidth(),
        color = color,
        shadow = shadow,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalSpacing = 4.dp,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            stats.forEach { stat ->
                val description = stat.description ?: "${stat.label} ${stat.value}"
                Column(Modifier.weight(stat.weight).clearAndSetSemantics { contentDescription = description }) {
                    GText(stat.label, style = GTheme.typography.caption.copy(fontSize = 11.5.sp), color = GTheme.colors.muted)
                    GText(
                        stat.value,
                        style =
                            GTheme.typography.body
                                .copy(fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                .gNum(),
                        maxLines = 1,
                    )
                }
            }
        }
        if (caption != null) {
            GText(
                caption,
                Modifier.padding(top = 0.dp),
                style = GTheme.typography.caption.copy(fontSize = 10.5.sp),
                color = GTheme.colors.muted,
            )
        }
    }
}

/** "4,508" 천 단위 쉼표 */
internal fun Long.recordThousands(): String = NumberFormat.getIntegerInstance(Locale.KOREA).format(this)
