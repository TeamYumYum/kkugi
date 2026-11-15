package com.nyamnyam.feature.growth.ui.badges

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme

/**
 * 마이 화면의 배지 자리에 꽂는 선반(S15P31E101-624 D6). member 모듈은 이 선반을 모르고 :app이 꽂는다.
 * 화면이 다시 보일 때마다 배지를 다시 읽는다.
 *
 * @param onOpen 선반을 눌렀다. :app이 배지 모음 화면으로 간다
 * @param enabled 꽂힌 화면이 잠겨 있으면 거짓이다. 그동안 선반은 눌리지 않는다(리뷰 F2)
 */
@Composable
fun BadgeShelfRoute(
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BadgeShelfViewModel = hiltViewModel(),
    enabled: Boolean = true,
) {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onRefresh() }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    GTheme { BadgeShelf(uiState = uiState, onOpen = onOpen, modifier = modifier, enabled = enabled) }
}
