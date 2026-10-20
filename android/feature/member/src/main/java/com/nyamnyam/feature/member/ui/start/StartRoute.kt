package com.nyamnyam.feature.member.ui.start

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.member.data.model.StartDestination

/**
 * 앱의 시작 경로. 첫 화면을 고르는 동안 빈 화면을 보이고, 고르면 [onDestination]으로 알린다. :app이 이 경로를 지우고 그 화면으로 간다.
 */
@Composable
fun StartRoute(
    onDestination: (StartDestination) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: StartViewModel = hiltViewModel(),
) {
    val destination by viewModel.destination.collectAsStateWithLifecycle()
    val currentOnDestination by rememberUpdatedState(onDestination)
    LaunchedEffect(destination) { destination?.let(currentOnDestination) }
    StartScreen(modifier = modifier)
}

/** 첫 화면을 고르는 짧은 동안 보이는 빈 화면. 디스크에서 토큰을 읽는 시간만큼이다 */
@Composable
fun StartScreen(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize().background(KkugiTheme.colors.bgLayerDefault))
}
