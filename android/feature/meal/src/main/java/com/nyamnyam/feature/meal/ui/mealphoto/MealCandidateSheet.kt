package com.nyamnyam.feature.meal.ui.mealphoto

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nyamnyam.designsystem.component.KkugiBottomSheet
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonVariant
import com.nyamnyam.designsystem.component.KkugiSelectBox
import com.nyamnyam.designsystem.theme.KkugiSpacing
import com.nyamnyam.feature.meal.data.RecognizedFood
import com.nyamnyam.feature.meal.data.RecognizedRegion
import com.nyamnyam.feature.meal.ui.mealentry.formatKcal

/**
 * 한 영역의 대안 후보를 고르는 시트(S15P31E101-660). 후보는 순위 차례이고 지금 고른 순위가 선택되어 보인다.
 * 맞는 후보가 없으면 맨 아래 `직접 검색`으로 바꾸기 모드의 M5를 연다.
 *
 * @param selectedRank 그 행이 지금 담은 후보의 순위. 검색으로 다른 음식을 담은 행이면 null이라 아무 후보도 선택되어 보이지 않는다
 */
@Composable
internal fun MealCandidateSheet(
    region: RecognizedRegion,
    selectedRank: Int?,
    onChoose: (rank: Int) -> Unit,
    onSearch: () -> Unit,
    onDismiss: () -> Unit,
) {
    KkugiBottomSheet(
        onDismissRequest = onDismiss,
        title = CandidateSheetTexts.TITLE,
        description = CandidateSheetTexts.DESCRIPTION,
        footer = {
            KkugiButton(
                text = CandidateSheetTexts.SEARCH,
                onClick = onSearch,
                modifier = Modifier.fillMaxWidth(),
                variant = KkugiButtonVariant.NeutralWeak,
            )
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(KkugiSpacing.x2)) {
            region.candidates.forEach { candidate ->
                KkugiSelectBox(
                    title = candidate.name,
                    description = CandidateSheetTexts.description(candidate),
                    selected = candidate.rank == selectedRank,
                    onClick = { onChoose(candidate.rank) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

internal object CandidateSheetTexts {
    const val TITLE = "다른 후보"
    const val DESCRIPTION = "사진과 비슷한 음식이에요. 먹은 음식을 골라 주세요."
    const val SEARCH = "직접 검색"

    /** 목록 음식은 `210g · 273kcal`, 목록 밖 음식은 `영양 정보 없음` */
    fun description(candidate: RecognizedFood): String =
        if (candidate.listed) "${candidate.grams}g · ${formatKcal(candidate.nutrition.kcal)}" else "영양 정보 없음"
}
