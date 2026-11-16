package com.nyamnyam.feature.workout.ui.airecommend

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme

/**
 * AI 추천 설문을 생명주기에 맞춰 연결한다. 만드는 중에도 뒤로 가기를 막지 않는다. 나가도 서버는 계속 만든다(결정 8).
 *
 * 실패 화면(W51)에서 뒤로 가면 설문으로 돌아간다.
 *
 * @param onBack 규칙 추천으로 돌아간다. 실패 화면의 "규칙 추천 보기"도 같다
 * @param onOpenResult 추천을 받았다. 설문은 뒤에 남겨 결과의 "다시 받기"로 돌아온다
 * @param onCreateRoutine 실패 화면의 "루틴 직접 만들기". 빈 루틴 편집을 연다
 */
@Composable
fun AiRoutineSurveyRoute(
    onBack: () -> Unit,
    onOpenResult: (Long) -> Unit,
    onCreateRoutine: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AiRoutineSurveyViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val currentOnOpenResult by rememberUpdatedState(onOpenResult)
    BackHandler(enabled = uiState.phase == SurveyPhase.FAILED, onBack = viewModel::onFailureDismissed)
    LaunchedEffect(uiState.openRecommendationId) {
        uiState.openRecommendationId?.let {
            viewModel.onResultOpened()
            currentOnOpenResult(it)
        }
    }
    GTheme {
        GAiRoutineSurveyScreen(
            uiState = uiState,
            actions =
                AiRoutineSurveyActions(
                    onBack = onBack,
                    onTimesSelected = viewModel::onTimesSelected,
                    onStyleSelected = viewModel::onStyleSelected,
                    onGoalSelected = viewModel::onGoalSelected,
                    onGoalNoteChanged = viewModel::onGoalNoteChanged,
                    onPartToggled = viewModel::onPartToggled,
                    onUpperBodyToggled = viewModel::onUpperBodyToggled,
                    onPartsCleared = viewModel::onPartsCleared,
                    onDiscomfortToggled = viewModel::onDiscomfortToggled,
                    onDiscomfortCleared = viewModel::onDiscomfortCleared,
                    onDiscomfortNoteChanged = viewModel::onDiscomfortNoteChanged,
                    onSessionLengthSelected = viewModel::onSessionLengthSelected,
                    onExperienceSelected = viewModel::onExperienceSelected,
                    onFreeTextChanged = viewModel::onFreeTextChanged,
                    onSubmit = viewModel::onSubmit,
                    onRetry = viewModel::onRetry,
                    onFailureDismissed = viewModel::onFailureDismissed,
                    onOpenRuleRecommend = onBack,
                    onCreateRoutine = onCreateRoutine,
                ),
            modifier = modifier,
            imeVisible = imeVisible,
        )
    }
}
