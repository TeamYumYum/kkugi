package com.nyamnyam.feature.meal.ui.mealhome

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GChip
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GProgressBar
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.R
import com.nyamnyam.feature.meal.ui.GMealLoading
import com.nyamnyam.feature.meal.ui.GMealNotice
import com.nyamnyam.feature.meal.ui.GMealPage
import com.nyamnyam.feature.meal.ui.gGrams
import com.nyamnyam.feature.meal.ui.gKcal
import com.nyamnyam.feature.meal.ui.mealentry.MealType
import java.math.BigDecimal
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** M7. 목표와 합계는 서버에서 받은 값만 사용한다. */
@Composable
fun GMealHomeScreen(
    uiState: MealHomeUiState,
    actions: MealHomeActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    GMealPage(stringResource(R.string.meal_home_title), modifier, snackbarHostState = snackbarHostState) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
        ) {
            GButton(stringResource(R.string.meal_home_previous_week), actions.onPreviousWeek, tone = GButtonTone.Neutral)
            GButton(stringResource(R.string.meal_home_today), actions.onToday, tone = GButtonTone.Neutral)
            GButton(
                stringResource(R.string.meal_home_next_week),
                actions.onNextWeek,
                enabled = uiState.canGoNextWeek,
                tone = GButtonTone.Neutral,
            )
        }
        GText(
            stringResource(R.string.meal_home_month, uiState.selectedDate.year, uiState.selectedDate.monthValue),
            color = GTheme.colors.muted,
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.tiny),
        ) {
            uiState.week.forEach { date ->
                GChip(
                    "${date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.KOREAN)} ${date.dayOfMonth}",
                    date == uiState.selectedDate,
                    { actions.onDateSelected(date) },
                    enabled = date <= uiState.today,
                )
            }
        }
        val day = uiState.day
        if (day != null) {
            GCard(Modifier.fillMaxWidth()) {
                GText(stringResource(R.string.meal_g_total, day.total.kcal.gKcal()), style = GTheme.typography.number)
                val target = day.targetKcal
                if (uiState.isToday && target != null && target > BigDecimal.ZERO) {
                    GText(stringResource(R.string.meal_g_goal, target.gKcal()), color = GTheme.colors.muted)
                    GProgressBar(day.total.kcal.toFloat() / target.toFloat())
                    GText(
                        stringResource(R.string.meal_g_remaining, (target - day.total.kcal).max(BigDecimal.ZERO).gKcal()),
                        color = GTheme.colors.primaryInk,
                    )
                }
                GText(
                    stringResource(
                        R.string.meal_g_nutrition,
                        day.total.carbohydrateG.gGrams(),
                        day.total.proteinG.gGrams(),
                        day.total.fatG.gGrams(),
                    ),
                )
            }
            if (day.meals.isEmpty()) GMealNotice(stringResource(R.string.meal_home_empty_date))
            day.meals.forEach { meal ->
                GCard(Modifier.fillMaxWidth().heightIn(min = 72.dp), onClick = { actions.onOpenMeal(meal.id) }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.gap)) {
                        GIcon("meal", null, tint = GTheme.colors.primaryInk)
                        Column(Modifier.weight(1f)) {
                            val type = MealType.entries.firstOrNull { it.name == meal.mealType }?.label ?: meal.mealType
                            GText(
                                "$type · ${meal.eatenAt.format(DateTimeFormatter.ofPattern("HH:mm"))}",
                                color = GTheme.colors.muted,
                                style = GTheme.typography.caption,
                            )
                            GText(meal.foodNames.joinToString(", "), style = GTheme.typography.button)
                            GText("${meal.nutrition.kcal.gKcal()}kcal")
                        }
                        GIcon("chev", null, tint = GTheme.colors.muted)
                    }
                }
            }
        } else if (uiState.failure != null) {
            GMealNotice(
                stringResource(
                    if (uiState.failure ==
                        MealHomeFailure.NETWORK
                    ) {
                        R.string.meal_home_network_failed
                    } else {
                        R.string.meal_home_failed
                    },
                ),
            )
            GButton(stringResource(R.string.meal_home_retry), actions.onRetry, Modifier.fillMaxWidth())
        } else {
            GMealLoading(stringResource(R.string.meal_home_loading))
        }
        if (uiState.isToday) {
            val unavailable = stringResource(R.string.meal_home_record_unavailable_state)
            GButton(
                stringResource(R.string.meal_home_record),
                actions.onRecord,
                Modifier.fillMaxWidth().semantics { if (uiState.isRecordUnavailable) stateDescription = unavailable },
                containerColor = if (uiState.isRecordUnavailable) GTheme.colors.disabledButton else GTheme.colors.ink,
                leadingIcon = { GIcon("plus", null, tint = GTheme.colors.surface) },
            )
            if (uiState.isRecordUnavailable) GMealNotice(stringResource(R.string.meal_home_record_offline_reason))
        }
    }
}
