package com.nyamnyam.feature.workout.ui.airecommend

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme

/**
 * AI 추천 설문을 생명주기에 맞춰 연결한다. 만드는 중에도 뒤로 가기를 막지 않는다. 나가도 서버는 계속 만든다(결정 8).
 *
 * @param onOpenResult 추천을 받았다. 설문은 뒤에 남겨 "설문 고쳐서 다시 받기"로 돌아온다
 */
@Composable
fun AiRoutineSurveyRoute(
    onBack: () -> Unit,
    onOpenResult: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AiRoutineSurveyViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnOpenResult by rememberUpdatedState(onOpenResult)
    LaunchedEffect(uiState.openRecommendationId) {
        uiState.openRecommendationId?.let {
            viewModel.onResultOpened()
            currentOnOpenResult(it)
        }
    }
    GTheme {
        GAiRoutineSurveyScreen(
            uiState = uiState,
            onBack = onBack,
            onTimesSelected = viewModel::onTimesSelected,
            onStyleSelected = viewModel::onStyleSelected,
            onGoalSelected = viewModel::onGoalSelected,
            onGoalNoteChanged = viewModel::onGoalNoteChanged,
            onPartToggled = viewModel::onPartToggled,
            onUpperBodyToggled = viewModel::onUpperBodyToggled,
            onPartsCleared = viewModel::onPartsCleared,
            onDiscomfortToggled = viewModel::onDiscomfortToggled,
            onDiscomfortNoteChanged = viewModel::onDiscomfortNoteChanged,
            onSessionLengthSelected = viewModel::onSessionLengthSelected,
            onExperienceSelected = viewModel::onExperienceSelected,
            onFreeTextChanged = viewModel::onFreeTextChanged,
            onSubmit = viewModel::onSubmit,
            onRetry = viewModel::onRetry,
            modifier = modifier,
        )
    }
}
