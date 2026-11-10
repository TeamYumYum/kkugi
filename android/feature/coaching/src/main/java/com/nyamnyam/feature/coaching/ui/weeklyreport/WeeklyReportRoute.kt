package com.nyamnyam.feature.coaching.ui.weeklyreport

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme

/**
 * 경로 인자로 받은 주를 ViewModel에 넘기고 상태를 [GWeeklyReportScreen]에 그린다. :app의 내비게이션 그래프가 등록한다(ADR-05).
 *
 * @param weekStartDate 경로 인자. 리포트의 주(월요일) ISO 날짜
 * @param onBack 앱바 뒤로. :app이 이전 화면으로 돌아간다
 * @param onOpenTargetCalorie 리포트 끝 "목표 칼로리 보기". 없으면 그 줄을 그리지 않는다(S15P31E101-604 D6)
 * @param onOpenWeightRecords 리포트 끝 "체중 기록하기". 없으면 그 줄을 그리지 않는다
 */
@Composable
fun WeeklyReportRoute(
    weekStartDate: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenTargetCalorie: (() -> Unit)? = null,
    onOpenWeightRecords: (() -> Unit)? = null,
    viewModel: WeeklyReportViewModel = hiltViewModel(),
) {
    LaunchedEffect(weekStartDate) { viewModel.open(weekStartDate) }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val navigation by viewModel.navigation.collectAsStateWithLifecycle()
    GTheme {
        GWeeklyReportScreen(
            uiState = uiState,
            onBack = onBack,
            onRetry = viewModel::onRetry,
            modifier = modifier,
            navigation = navigation,
            onPrevious = viewModel::onPrevious,
            onNext = viewModel::onNext,
            onOpenTargetCalorie = onOpenTargetCalorie,
            onOpenWeightRecords = onOpenWeightRecords,
        )
    }
}
