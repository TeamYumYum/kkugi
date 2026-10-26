package com.nyamnyam.feature.meal.ui.mealhome

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.feature.meal.R

/**
 * 상태와 콜백만 받는 무상태 화면. ViewModel은 받지 않는다(규칙 screen-no-viewmodel-param).
 * 상태 수집은 [MealHomeRoute]가 맡는다. 다른 feature나 :app이 조립할 공개 Composable이다(ADR-05).
 */
@Composable
fun MealHomeScreen(
    uiState: MealHomeUiState,
    onRefresh: () -> Unit,
    onSearchFoods: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = "MealHome")
        if (uiState.isLoading) {
            CircularProgressIndicator()
        }
        Button(onClick = onRefresh, enabled = !uiState.isLoading) {
            Text(text = "새로고침")
        }
        // 음식 검색 화면 입구(S15P31E101-236). 식사 탭 화면을 채우는 작업이 자리를 다시 정한다
        Button(onClick = onSearchFoods) {
            Text(text = stringResource(R.string.meal_home_search_entry))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun MealHomeScreenPreview() {
    MealHomeScreen(
        uiState = MealHomeUiState(),
        onRefresh = {},
        onSearchFoods = {},
    )
}
