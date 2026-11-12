package com.nyamnyam.feature.workout.ui.workoutsession

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.model.SessionRest
import com.nyamnyam.feature.workout.data.rest.RestAlertState
import com.nyamnyam.feature.workout.data.rest.RestEndNotifier
import kotlinx.coroutines.delay
import java.time.Instant

/**
 * 상태를 수집해 [WorkoutSessionScreen]에 넘긴다. 화면이 보이는 동안 1초마다 지금 시각을 갱신해 경과 시간과 남은 휴식을 다시 계산한다(플랜 결정 18).
 * 화면이 앞에 있는 동안 휴식이 끝나면 권한이 필요 없는 화면 햅틱을 한 번 준다(Q3). 화면이 보이지 않을 때는 알람이 알림을 보낸다.
 * 화면이 RESUMED인 동안은 [RestAlertState.sessionScreenVisible]을 켜 알림을 막고, 한 휴식은 알림과 햅틱 중 먼저 차지한 쪽만 알린다(S15P31E101-327 리뷰 E).
 * 복귀할 때마다 알림 권한을 다시 읽고, 바뀌었으면 남은 휴식을 다시 예약한다(리뷰 C).
 * 종목 추가 결과는 검색 화면이 이 화면 항목의 SavedStateHandle에 둔 ID를 복귀 때 [consumeSelectedExerciseId]로 한 번 받는다.
 * 운동을 끝내면 [onFinished]를 끝낸 세션 ID로(S15P31E101-102), 취소하면 [onExit]를 한 번 부른다(S15P31E101-99).
 * 왼쪽 위 ⌄와 뒤로 가기는 [onBack]으로 화면만 접는다. 운동은 계속된다(W5′-1). 끝내기 전 확인 화면에서는 운동으로 돌아간다.
 */
@Composable
fun WorkoutSessionRoute(
    onBack: () -> Unit,
    onAddExercise: () -> Unit,
    consumeSelectedExerciseId: () -> Long?,
    onExit: () -> Unit,
    onFinished: (clientId: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: WorkoutSessionViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    BackHandler(enabled = !imeVisible, onBack = onBack)
    // 끝내기 전 확인 화면(W31)에서 뒤로 가면 운동 화면을 나가지 않고 운동으로 돌아간다
    BackHandler(enabled = !imeVisible && uiState.finishSheet != null, onBack = viewModel::onFinishDismiss)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        consumeSelectedExerciseId()?.let(viewModel::onExerciseSelected)
    }
    val context = LocalContext.current
    val activity = LocalActivity.current
    var restAlert by remember { mutableStateOf(RestAlertPermission.GRANTED) }
    LifecycleResumeEffect(Unit) {
        RestAlertState.sessionScreenVisible = true
        val current = restAlertPermission(context)
        if (current != restAlert) viewModel.onAlertPermissionChanged()
        restAlert = current
        onPauseOrDispose { RestAlertState.sessionScreenVisible = false }
    }
    // 두 번 거부해 시스템 창이 더 뜨지 않으면 거부 결과만 바로 오므로 알림 설정을 연다(결정 11)
    val notificationRequest =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted && activity?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == false) {
                context.openNotificationSettings()
            }
            restAlert = restAlertPermission(context)
        }
    LaunchedEffect(uiState.exited) {
        if (uiState.exited) uiState.finishedClientId?.let(onFinished) ?: onExit()
    }
    var now by remember { mutableStateOf(Instant.now()) }
    val rest = uiState.session?.rest
    val haptic = LocalHapticFeedback.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(rest, lifecycle) {
        if (rest == null) return@LaunchedEffect
        // 화면 시각은 아래 경과 시간 루프 하나만 갱신한다. 이 루프는 휴식 끝만 알아챈다(리뷰 F5)
        runRestCountdown(lifecycle, rest, Instant::now, onTick = {}) {
            // 화면이 보이지 않던 사이(회전·백그라운드) 알림이 이미 알렸으면 햅틱을 주지 않는다(리뷰 E)
            if (RestAlertState.claimForScreen(rest.endsAt.toEpochMilli())) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            viewModel.onRestFinished()
        }
    }
    // 앱바의 경과 시간을 초마다 다시 그린다. 화면이 RESUMED인 동안만 돈다(S15P31E101-642)
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val current = Instant.now()
                now = current
                delay(MILLIS_PER_SECOND - current.toEpochMilli() % MILLIS_PER_SECOND)
            }
        }
    }
    val onRestAlertPermission = {
        when (restAlert) {
            RestAlertPermission.NOTIFICATION_OFF ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    context.openNotificationSettings()
                }
            RestAlertPermission.CHANNEL_OFF ->
                context.startActivity(
                    Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        .putExtra(Settings.EXTRA_CHANNEL_ID, RestEndNotifier.CHANNEL_ID),
                )
            RestAlertPermission.EXACT_ALARM_OFF ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    context.startActivity(
                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")),
                    )
                }
            RestAlertPermission.GRANTED -> Unit
        }
    }
    val currentPermissionAction by rememberUpdatedState(onRestAlertPermission)
    val actions =
        remember(viewModel, onBack, onAddExercise) {
            WorkoutSessionActions(
                onBack = onBack,
                onInputChanged = viewModel::onInputChanged,
                onWeightStep = viewModel::onWeightStep,
                onCompleteSet = viewModel::onCompleteSet,
                onSetSelected = viewModel::onSetSelected,
                onUncomplete = viewModel::onUncomplete,
                onEditInputChanged = viewModel::onEditInputChanged,
                onEditSave = viewModel::onEditSave,
                onEditDismiss = viewModel::onEditDismiss,
                onRemoveSet = viewModel::onRemoveSet,
                onAddSet = viewModel::onAddSet,
                onAddExercise = onAddExercise,
                onCatalogRetry = viewModel::onCatalogRetry,
                onViewExercise = viewModel::onViewExercise,
                onExerciseList = viewModel::onExerciseList,
                onExerciseDoneShown = viewModel::onExerciseDoneShown,
                onToastShown = viewModel::onToastShown,
                onRestExtend = viewModel::onRestExtend,
                onRestUndo = viewModel::onRestUndo,
                onRestSkip = viewModel::onRestSkip,
                onRestEndedDismiss = viewModel::onRestEndedDismiss,
                onRetrySave = viewModel::onRetrySave,
                onRestAlertPermission = { currentPermissionAction() },
                onSkipExercise = viewModel::onSkipExercise,
                onSkipConfirm = viewModel::onSkipConfirm,
                onSkipDismiss = viewModel::onSkipDismiss,
                onUnskipExercise = viewModel::onUnskipExercise,
                onFinishRequest = viewModel::onFinishRequest,
                onEndTimePicker = viewModel::onEndTimePicker,
                onEndTimeSelected = viewModel::onEndTimeSelected,
                onEndTimeFinish = viewModel::onFinishConfirm,
                onFinishDismiss = viewModel::onFinishDismiss,
                onFinishConfirm = viewModel::onFinishConfirm,
                onDiscardRequest = viewModel::onDiscardRequest,
                onCancelDialogDismiss = viewModel::onCancelDialogDismiss,
                onCancelConfirm = viewModel::onCancelConfirm,
            )
        }
    GTheme {
        WorkoutSessionScreen(
            uiState = uiState,
            now = now,
            restAlert = restAlert,
            actions = actions,
            modifier = modifier,
        )
    }
}

private const val MILLIS_PER_SECOND = 1000L

/**
 * 화면이 RESUMED인 동안만 초마다 [onTick]을 부르고, 휴식이 끝나면 [onOver]를 한 번 부른다.
 * 멈춘 동안(앱이 뒤에 있음, 다른 탭, 회전 사이)은 돌지 않아 그사이 끝난 휴식은 알림 경로가 차지한다(S15P31E101-398).
 * 다시 RESUMED가 되면 지금 시각으로 바로 다시 계산하므로, 지난 휴식은 그때 [onOver]로 끝난다
 */
internal suspend fun runRestCountdown(
    lifecycle: Lifecycle,
    rest: SessionRest,
    now: () -> Instant,
    onTick: (Instant) -> Unit,
    onOver: () -> Unit,
) {
    var over = false
    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
        while (!over) {
            val current = now()
            onTick(current)
            if (rest.isOver(current)) {
                over = true
                onOver()
            } else {
                // 다음 초 경계에서 다시 계산한다
                delay(MILLIS_PER_SECOND - current.toEpochMilli() % MILLIS_PER_SECOND)
            }
        }
    }
}

/** 알림이 꺼져 있으면 그것이 먼저다. 채널은 처음 알릴 때 만들므로 없으면 켜진 것으로 본다. 정확한 알람은 API 31 이상에서만 따로 허용한다 */
internal fun restAlertPermission(context: Context): RestAlertPermission {
    val notifications = context.getSystemService(NotificationManager::class.java)
    return when {
        !notifications.areNotificationsEnabled() -> RestAlertPermission.NOTIFICATION_OFF
        notifications.getNotificationChannel(RestEndNotifier.CHANNEL_ID)?.importance == NotificationManager.IMPORTANCE_NONE ->
            RestAlertPermission.CHANNEL_OFF
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms() -> RestAlertPermission.EXACT_ALARM_OFF
        else -> RestAlertPermission.GRANTED
    }
}

private fun Context.openNotificationSettings() =
    startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
