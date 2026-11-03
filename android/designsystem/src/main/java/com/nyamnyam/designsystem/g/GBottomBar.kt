package com.nyamnyam.designsystem.g

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.nyamnyam.designsystem.component.KkugiTab

/** Four destinations and an independent capture action from the G tab markup. */
@Composable
fun GBottomBar(
    selected: KkugiTab,
    onSelect: (KkugiTab) -> Unit,
    onCapture: () -> Unit,
    modifier: Modifier = Modifier,
    captureAvailable: Boolean = true,
) {
    Row(
        modifier
            .fillMaxWidth()
            .background(GTheme.colors.ink, RoundedCornerShape(topStart = GTheme.radius.sheet, topEnd = GTheme.radius.sheet))
            .selectableGroup()
            .padding(horizontal = GTheme.spacing.small, vertical = GTheme.spacing.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(KkugiTab.Home, KkugiTab.Meal, null, KkugiTab.Workout, KkugiTab.My).forEach { tab ->
            if (tab == null) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(
                        onClick = onCapture,
                        modifier =
                            Modifier
                                .size(GTheme.spacing.buttonHeight)
                                .semantics {
                                    if (!captureAvailable) stateDescription = "사용할 수 없음, 인터넷 연결 필요"
                                }.background(if (captureAvailable) GTheme.colors.primary else GTheme.colors.disabled, CircleShape),
                    ) {
                        GIcon("cam", "식사 촬영", tint = GTheme.colors.surface)
                    }
                }
            } else {
                val (icon, label) =
                    when (tab) {
                        KkugiTab.Home -> "home" to "홈"
                        KkugiTab.Meal -> "meal" to "식사"
                        KkugiTab.Workout -> "dumb" to "운동"
                        else -> "user" to "마이"
                    }
                val color = if (selected == tab) GTheme.colors.primary else GTheme.colors.disabled
                Column(
                    Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = GTheme.spacing.touchTarget)
                        .selectable(selected = selected == tab, role = Role.Tab, onClick = { onSelect(tab) }),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(GTheme.spacing.tiny, Alignment.CenterVertically),
                ) {
                    GIcon(icon, null, tint = color)
                    GText(label, style = GTheme.typography.caption, color = color)
                }
            }
        }
    }
}
