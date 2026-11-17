package com.nyamnyam.feature.workout.ui.routinelist

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.rememberGToastState
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.ui.routineeditor.datesLabel
import com.nyamnyam.feature.workout.ui.routineeditor.rememberIsOnline
import com.nyamnyam.feature.workout.ui.routinerecommend.RoutineRecommendResult
import com.nyamnyam.feature.workout.ui.routinerecommend.recommendImportedMessage

/**
 * 상태를 생명주기에 맞춰 수집해 [GRoutineListScreen]에 넘긴다. 편집 화면에서 돌아오면 사본을 다시 읽는다.
 * 안내(삭제함, 일정 넣음 등)는 잠깐 보이는 알림으로 띄우고 바로 소비한다. 기기의 연결 상태를 보고 메뉴의 쓰기 동작을 막는다(W19).
 *
 * @param consumeRoutineGone 편집 화면이 "없는 루틴"으로 돌아왔는지 한 번 소비한다. :app이 SavedStateHandle로 연결한다
 * @param consumeRecommendResult 추천 화면이 남긴 결과를 한 번 소비한다(S15P31E101-490)
 * @param onStartRoutine 카드의 재생 버튼과 메뉴의 "지금 운동 시작". 그 루틴으로 일정 없이 바로 운동을 시작한다(S15P31E101-762)
 * @param consumeRoutineCreated 편집 화면이 새 루틴을 저장하고 돌아왔는지 한 번 소비한다. 목표가 없으면 선택 시트를 연다(S15P31E101-358)
 */
@Composable
fun RoutineListRoute(
    onBack: () -> Unit,
    onOpenRoutine: (Long) -> Unit,
    onCreateRoutine: () -> Unit,
    modifier: Modifier = Modifier,
    onStartRoutine: (Long) -> Unit = {},
    consumeRoutineGone: () -> Boolean = { false },
    consumeRoutineCreated: () -> Boolean = { false },
    onOpenRecommend: (Int) -> Unit = {},
    consumeRecommendResult: () -> RoutineRecommendResult? = { null },
    consumeRecommendCount: () -> Int? = { null },
    viewModel: RoutineListViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnOpenRecommend by rememberUpdatedState(onOpenRecommend)
    BackHandler(onBack = onBack)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val recommendResult = consumeRecommendResult()
        val recommendCount = consumeRecommendCount()
        when {
            consumeRoutineGone() -> viewModel.onRoutineGone()
            consumeRoutineCreated() -> viewModel.onRoutineCreated()
            recommendResult != null -> viewModel.onRecommendResult(recommendResult, recommendCount)
            else -> viewModel.onResume()
        }
    }
    LaunchedEffect(uiState.openRecommend) {
        uiState.openRecommend?.let {
            viewModel.onRecommendOpened()
            currentOnOpenRecommend(it)
        }
    }
    val isOnline = rememberIsOnline()
    val toastState = rememberGToastState()
    val noticeText =
        uiState.notice?.let { notice ->
            val count = uiState.importedCount
            if (notice == RoutineListNotice.RECOMMEND_SAVED &&
                count != null
            ) {
                recommendImportedMessage(count)
            } else {
                stringResource(notice.message())
            }
        }
    LaunchedEffect(uiState.notice) {
        if (noticeText != null) {
            toastState.show(noticeText)
            viewModel.onNoticeDismissed()
        }
    }
    val scheduledText =
        uiState.scheduledDates?.let { dates ->
            stringResource(R.string.w_routine_dates_done, datesLabel(dates) ?: stringResource(R.string.w_routine_dates_count, dates.size))
        }
    LaunchedEffect(uiState.scheduledDates) {
        if (scheduledText != null) {
            toastState.show(scheduledText)
            viewModel.onScheduledConsumed()
        }
    }
    GTheme {
        GRoutineListScreen(
            uiState = uiState,
            actions =
                RoutineListActions(
                    onBack = onBack,
                    onRefresh = viewModel::onRefresh,
                    onOpenRoutine = onOpenRoutine,
                    onCreateRoutine = onCreateRoutine,
                    onStartRoutine = { id ->
                        viewModel.onMenuDismissed()
                        onStartRoutine(id)
                    },
                    onOpenRecommend = viewModel::onOpenRecommend,
                    onGoalSelected = viewModel::onGoalSelected,
                    onGoalSave = viewModel::onGoalSave,
                    onGoalSheetDismissed = viewModel::onGoalSheetDismissed,
                    onRecommendPromptAccept = viewModel::onRecommendPromptAccepted,
                    onRecommendPromptDismiss = viewModel::onRecommendPromptDismissed,
                    onOpenMenu = viewModel::onOpenMenu,
                    onMenuDismissed = viewModel::onMenuDismissed,
                    onOpenDates = viewModel::onOpenDates,
                    onDeleteRequested = viewModel::onDeleteRequested,
                    onDeleteDismissed = viewModel::onDeleteDismissed,
                    onDeleteConfirmed = viewModel::onDeleteConfirmed,
                    onToggleDate = viewModel::onToggleDate,
                    onConfirmDates = viewModel::onConfirmDates,
                    onDatesDismissed = viewModel::onDatesDismissed,
                ),
            modifier = modifier,
            isOnline = isOnline,
            toastState = toastState,
        )
    }
}

/** 목록 안내 문구. 잠깐 보이는 알림으로 띄운다 */
private fun RoutineListNotice.message(): Int =
    when (this) {
        RoutineListNotice.CONNECTION -> R.string.routine_list_connection_failed
        RoutineListNotice.REFRESH_FAILED -> R.string.routine_list_refresh_failed
        RoutineListNotice.GONE -> R.string.routine_list_gone
        RoutineListNotice.RECOMMEND_SAVED -> R.string.routine_list_recommend_saved
        RoutineListNotice.DELETED -> R.string.w_routine_deleted
        RoutineListNotice.DELETE_CONNECTION -> R.string.w_routine_delete_offline
        RoutineListNotice.DELETE_FAILED -> R.string.w_routine_delete_failed_other
    }
