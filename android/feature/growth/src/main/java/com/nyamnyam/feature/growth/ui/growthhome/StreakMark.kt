package com.nyamnyam.feature.growth.ui.growthhome

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.feature.growth.R

/**
 * 하루에 한 일을 그림 하나로 나타낸다. 성장 길 블럭과 스트릭 달력이 같은 표시를 쓴다(S15P31E101-658·659).
 * 식단은 포크(╲), 운동은 덤벨(╱)이고 둘 다면 두 축이 X자로 겹친다.
 */
enum class StreakMark {
    NONE,
    DIET,
    WORKOUT,
    BOTH,
    ;

    companion object {
        /** 식단은 하루 목표를 달성한 날만, 운동은 기록한 날만 표시한다. 미달성과 판정 없음은 둘 다 표시하지 않는다 */
        fun of(
            dietAchieved: Boolean,
            workedOut: Boolean,
        ): StreakMark =
            when {
                dietAchieved && workedOut -> BOTH
                dietAchieved -> DIET
                workedOut -> WORKOUT
                else -> NONE
            }
    }
}

/**
 * [StreakMark.NONE]이면 아무것도 그리지 않는다. 설명은 부르는 쪽이 날짜와 함께 한 문장으로 붙인다.
 * 포크는 [tint]로, 덤벨은 [workoutTint]로 그린다. 기본은 같은 색이고, 식단 파랑·운동 분홍을 나눠 쓰려면 둘 다 준다.
 */
@Composable
internal fun StreakMarkIcon(
    mark: StreakMark,
    size: Dp,
    tint: Color,
    modifier: Modifier = Modifier,
    workoutTint: Color = tint,
) {
    if (mark == StreakMark.NONE) return
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        if (mark == StreakMark.WORKOUT || mark == StreakMark.BOTH) {
            KkugiIcon(icon = KkugiIcons.dumbbellFill, contentDescription = null, size = size, tint = workoutTint)
        }
        if (mark == StreakMark.DIET || mark == StreakMark.BOTH) {
            KkugiIcon(icon = R.drawable.growth_ic_fork_diagonal, contentDescription = null, size = size, tint = tint)
        }
    }
}
