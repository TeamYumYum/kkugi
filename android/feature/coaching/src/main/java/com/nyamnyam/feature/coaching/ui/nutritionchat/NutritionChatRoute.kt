package com.nyamnyam.feature.coaching.ui.nutritionchat

import android.app.Activity
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme

object NutritionChatNavigation {
    const val ROUTE = "nutrition-chat"
}

@Composable
fun NutritionChatRoute(
    onBack: () -> Unit,
    onLoginRequired: () -> Unit,
    onOnboardingRequired: () -> Unit,
    viewModel: NutritionChatViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val window =
        generateSequence(LocalContext.current) { (it as? ContextWrapper)?.baseContext }
            .filterIsInstance<Activity>()
            .firstOrNull()
            ?.window
    // Until the common keyboard fix is merged, don't let adjustPan shift the chat twice.
    // Restore the previous activity policy when leaving this screen.
    DisposableEffect(window) {
        val previous = window?.attributes?.softInputMode
        if (window != null && previous != null) {
            window.setSoftInputMode(
                (previous and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST.inv()) or
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
            )
        }
        onDispose { if (window != null && previous != null) window.setSoftInputMode(previous) }
    }
    LaunchedEffect(state.loginRequired, state.onboardingRequired) {
        if (state.loginRequired) {
            onLoginRequired()
        } else if (state.onboardingRequired) {
            onOnboardingRequired()
        }
    }
    GTheme {
        NutritionChatScreen(state, viewModel::onDraftChanged, viewModel::onSend, viewModel::onCancel, viewModel::onAsk, onBack)
    }
}
