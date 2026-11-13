package com.nyamnyam.feature.meal.ui.mealhome

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme

/**
 * ViewModel 상태를 생명주기에 맞춰 수집해 [MealHomeScreen]에 넘긴다(M7 식사 목록, 연결이 없으면 M9).
 * 화면이 다시 보일 때(RESUMED) ViewModel에 알려 고른 날짜를 다시 불러오게 한다(D5).
 * ViewModel은 Hilt가 만든다(hiltViewModel, ADR-06). :app의 내비게이션 그래프가 이 Route를 식사 탭 경로에 등록한다(ADR-05).
 *
 * @param onCapture 오늘의 빈 끼니 칸이나 기록 메뉴의 "사진 찍기"를 눌렀을 때. :app이 촬영으로 보낸다
 * @param onPickPhoto 기록 메뉴의 "앨범에서 고르기". :app이 사진 선택으로 보낸다
 * @param onSearchFood 기록 메뉴의 "음식 이름으로 찾기". :app이 사진 없는 검색 기록으로 보낸다
 * @param onOpenMeal 식사 카드를 눌렀을 때. :app이 그 식사의 상세로 보낸다(S15P31E101-255)
 */
@Composable
fun MealHomeRoute(
    onCapture: () -> Unit,
    onPickPhoto: () -> Unit,
    onSearchFood: () -> Unit,
    onOpenMeal: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MealHomeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResumed() }

    GTheme {
        MealHomeScreen(
            uiState = uiState,
            actions =
                MealHomeActions(
                    onDateSelected = viewModel::onDateSelected,
                    onRetry = viewModel::onRetry,
                    onCapture = onCapture,
                    onPickPhoto = onPickPhoto,
                    onSearchFood = onSearchFood,
                    onOpenMeal = onOpenMeal,
                ),
            modifier = modifier,
        )
    }
}
