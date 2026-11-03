package com.nyamnyam.feature.member.ui.notification

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme

/**
 * 홈 첫 진입의 알림 권한 안내(Q-MEMBER-16, 플랜 S15P31E101-363 D8). :app이 홈 경로에서 홈 위에 겹쳐 둔다. 안내를 보일 때가 아니면 아무것도
 * 그리지 않는다. "알림 받기"는 물은 것으로 기록한 뒤 시스템 권한 창을 띄우고, 결과는 기다리지 않는다. 거절해도 홈은 그대로 쓴다.
 */
@Composable
fun NotificationPermissionPromptRoute(viewModel: NotificationPermissionPromptViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val visible by viewModel.visible.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    LaunchedEffect(Unit) {
        val granted =
            Build.VERSION.SDK_INT < NotificationPermissionPromptViewModel.PERMISSION_SDK ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        viewModel.onEntered(sdkInt = Build.VERSION.SDK_INT, granted = granted)
    }

    if (!visible) return
    NotificationPermissionPromptDialog(
        onAllow = {
            viewModel.onAnswered()
            if (Build.VERSION.SDK_INT >= NotificationPermissionPromptViewModel.PERMISSION_SDK) {
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        },
        onLater = viewModel::onAnswered,
    )
}

@Composable
internal fun NotificationPermissionPromptDialog(
    onAllow: () -> Unit,
    onLater: () -> Unit,
) {
    GTheme {
        AlertDialog(
            title = { GText(NotificationPermissionPromptTexts.TITLE, style = GTheme.typography.section) },
            text = { GText(NotificationPermissionPromptTexts.DESCRIPTION) },
            onDismissRequest = onLater,
            confirmButton = { GButton(NotificationPermissionPromptTexts.ALLOW, onAllow) },
            dismissButton = { GButton(NotificationPermissionPromptTexts.LATER, onLater, tone = GButtonTone.Outline) },
            containerColor = GTheme.colors.surface,
        )
    }
}
