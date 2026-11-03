package com.nyamnyam.feature.meal.ui.mealphoto

import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.data.MealPhotoRecognition
import com.nyamnyam.feature.meal.ui.foodsearch.FoodSearchActions
import com.nyamnyam.feature.meal.ui.foodsearch.FoodSearchScreen
import com.nyamnyam.feature.meal.ui.foodsearch.FoodSearchViewModel
import com.nyamnyam.feature.meal.ui.mealentry.MealSavedScreen

/**
 * 시스템 카메라(원본 해상도를 앱 캐시 파일에 저장)와 시스템 사진 선택기로 사진을 받는다. 둘 다 앱의 권한 선언이나 요청이 필요 없다.
 * 썸네일만 돌려주는 TakePicturePreview는 인식에 쓸 해상도가 아니라 쓰지 않는다.
 *
 * 인식 결과가 오면 같은 목적지에서 확인 화면으로 넘어간다(S15P31E101-262). 후보와 미리보기를 내비게이션 인자로 넘기지 않고
 * 같은 백스택 항목의 두 ViewModel이 메모리로 주고받으므로, 이 목적지를 떠나면 사진·인식·초안이 함께 사라진다(ADR-0023).
 *
 * @param onSaved 저장 완료 화면에서 확인을 누르거나 뒤로 가면. 식단 탭으로 간다
 */
@Composable
fun MealPhotoRoute(
    onBack: () -> Unit,
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MealPhotoViewModel = hiltViewModel(),
    confirmViewModel: MealPhotoConfirmViewModel = hiltViewModel(),
    foodSearchViewModel: FoodSearchViewModel = hiltViewModel(key = FOOD_SEARCH_KEY),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val recognition = uiState.recognition
    if (recognition != null) {
        GTheme {
            GMealPhotoConfirmContent(
                recognition,
                uiState.preview,
                onBack,
                onSaved,
                confirmViewModel,
                foodSearchViewModel,
                modifier,
                viewModel::chooseAnotherPhoto,
            )
        }
        return
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture(), viewModel::onCaptureResult)
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            viewModel.onPhotoPicked(uri?.toString())
        }
    GTheme {
        GMealPhotoScreen(
            uiState = uiState,
            actions =
                MealPhotoActions(
                    onBack = onBack,
                    onTakePhoto = {
                        viewModel.startCapture()?.let { target ->
                            try {
                                camera.launch(target.toUri())
                            } catch (_: ActivityNotFoundException) {
                                viewModel.onCameraUnavailable()
                            } catch (_: SecurityException) {
                                // 다른 모듈이 CAMERA 권한을 선언하면 시스템이 카메라 인텐트를 막는다. 앱을 끝내지 않고 앨범을 안내한다
                                viewModel.onCameraUnavailable()
                            }
                        }
                    },
                    onPickPhoto = {
                        // 선택기는 화면을 덮기 전까지 누름을 더 받는다. 이미 열었으면 다시 열지 않는다
                        if (viewModel.startPick()) {
                            try {
                                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            } catch (_: ActivityNotFoundException) {
                                viewModel.onPhotoPicked(null)
                            }
                        }
                    },
                    onSend = viewModel::send,
                ),
            modifier = modifier,
        )
    }
}

@Composable
private fun MealPhotoConfirmContent(
    recognition: MealPhotoRecognition,
    preview: Bitmap?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    viewModel: MealPhotoConfirmViewModel,
    foodSearchViewModel: FoodSearchViewModel,
    modifier: Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    if (uiState.recognitionId != recognition.recognitionId) {
        // 처음 한 번만 초안을 만든다. 회전 뒤에는 같은 인식이라 ViewModel이 무시한다
        LaunchedEffect(recognition.recognitionId) { viewModel.start(recognition) }
        return
    }
    uiState.savedMeal?.let { saved ->
        BackHandler(onBack = onSaved)
        MealSavedScreen(savedMeal = saved, onDone = onSaved, modifier = modifier)
        return
    }
    if (uiState.isSearching) {
        val searchState by foodSearchViewModel.uiState.collectAsStateWithLifecycle()
        val replacing = uiState.replacingKey != null
        // 검색을 닫을 때마다 고른 음식을 비운다. 남은 선택이 다음 검색(특히 바꾸기)에서 순번 없는 음식으로 더해지지 않게 한다
        val clearSelection = { searchState.selectedFoods.forEach(foodSearchViewModel::onFoodToggled) }
        val closeSearch = {
            clearSelection()
            viewModel.onSearchClosed()
        }
        val finishAdding = {
            viewModel.onFoodsAdded(searchState.selectedFoods)
            clearSelection()
        }
        BackHandler(onBack = closeSearch)
        FoodSearchScreen(
            // 바꾸기는 음식 하나를 누르면 바로 끝나므로 담기 표시와 "계속" 버튼을 보이지 않는다
            uiState = if (replacing) searchState.copy(selectedFoods = emptyList()) else searchState,
            actions =
                FoodSearchActions(
                    onBack = closeSearch,
                    onKeywordChanged = foodSearchViewModel::onKeywordChanged,
                    onFoodToggled = if (replacing) viewModel::onFoodReplaced else foodSearchViewModel::onFoodToggled,
                    onLoadMore = foodSearchViewModel::onLoadMore,
                    onRetry = foodSearchViewModel::onRetry,
                    onContinue = if (replacing) closeSearch else finishAdding,
                    onDirectEntry = if (replacing) closeSearch else finishAdding,
                ),
            modifier = modifier,
        )
        return
    }
    val requestBack = { if (viewModel.onBackRequested()) onBack() }
    BackHandler(onBack = requestBack)
    MealPhotoConfirmScreen(
        uiState = uiState,
        preview = preview,
        actions =
            MealPhotoConfirmActions(
                onBack = requestBack,
                onGramsChanged = viewModel::onGramsChanged,
                onFoodRemoved = viewModel::onFoodRemoved,
                onFoodReplace = viewModel::onReplaceRequested,
                onSearchFoods = viewModel::onSearchOpened,
                onDirectNameChanged = viewModel::onDirectNameChanged,
                onDirectFoodAdded = viewModel::onDirectFoodAdded,
                onMealTypeChanged = viewModel::onMealTypeChanged,
                onTimeChanged = viewModel::onTimeChanged,
                onSave = viewModel::save,
                onDiscardConfirmed = {
                    viewModel.onDiscardDismissed()
                    onBack()
                },
                onDiscardDismissed = viewModel::onDiscardDismissed,
            ),
        modifier = modifier,
    )
}

/** 확인 화면 전용 검색 ViewModel의 키. 같은 목적지에서 사진·확인 ViewModel과 따로 만든다 */
private const val FOOD_SEARCH_KEY = "meal-photo-food-search"
