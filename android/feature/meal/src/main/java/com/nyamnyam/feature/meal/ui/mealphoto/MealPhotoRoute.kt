package com.nyamnyam.feature.meal.ui.mealphoto

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.withResumed
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.ui.foodsearch.FoodSearchViewModel

/**
 * 들어오면 곧바로 시스템 카메라(원본 해상도를 앱 캐시 파일에 저장)를 열고, 찍으면 읽어서 바로 인식에 보낸다.
 * 카메라 인텐트라 앱의 권한 선언이나 요청이 필요 없다. 썸네일만 돌려주는 TakePicturePreview는 인식에 쓸 해상도가 아니라 쓰지 않는다.
 * 읽고 보내는 동안은 M2 인식 중, 실패하면 오류 화면을 보인다. 카메라를 취소하면 목적지를 떠난다.
 *
 * 인식 결과가 오면 같은 목적지에서 확인 화면으로 넘어간다(S15P31E101-262). 후보와 미리보기를 내비게이션 인자로 넘기지 않고
 * 같은 백스택 항목의 두 ViewModel이 메모리로 주고받으므로, 이 목적지를 떠나면 사진·인식·초안이 함께 사라진다(ADR-0023).
 *
 * 앨범([MealPhotoSource.GALLERY])이면 카메라 대신 시스템 사진 선택기를 열고, 고른 사진을 같은 흐름으로 읽어 보낸다.
 *
 * @param onSaved 저장 완료 화면에서 확인을 누르거나 뒤로 가면. 식단 탭으로 간다
 * @param source 사진을 가져올 곳. 다시 고르기도 같은 곳을 다시 연다
 */
@Composable
fun MealPhotoRoute(
    onBack: () -> Unit,
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
    source: MealPhotoSource = MealPhotoSource.CAMERA,
    viewModel: MealPhotoViewModel = hiltViewModel(),
    confirmViewModel: MealPhotoConfirmViewModel = hiltViewModel(),
    foodSearchViewModel: FoodSearchViewModel = hiltViewModel(key = FOOD_SEARCH_KEY),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // 카메라를 취소했다. 결과는 화면이 RESUMED가 되기 전에 오고, :app의 뒤로 가기는 RESUMED일 때만 꺼내므로
    // 그 자리에서 onBack을 부르면 무시되어 빈 바탕이 남는다. RESUMED가 된 뒤에 떠난다
    var cameraCancelled by rememberSaveable { mutableStateOf(false) }
    if (cameraCancelled) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(Unit) { lifecycle.withResumed { onBack() } }
    }
    // 프로세스가 종료됐다 돌아와도 결과를 받도록 화면 상태와 상관없이 늘 등록한다
    val camera =
        rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
            viewModel.onCaptureResult(success)
            if (!success) cameraCancelled = true
        }
    val openCamera = {
        // 이미 촬영이 진행 중이거나(회전, 프로세스 복원) 읽고 보내는 중이면 null이라 카메라를 다시 열지 않는다
        viewModel.startCapture()?.let { target ->
            try {
                camera.launch(target.toUri())
            } catch (_: ActivityNotFoundException) {
                viewModel.onCameraUnavailable()
            } catch (_: SecurityException) {
                // 다른 모듈이 CAMERA 권한을 선언하면 시스템이 카메라 인텐트를 막는다. 앱을 끝내지 않고 오류 화면을 보인다
                viewModel.onCameraUnavailable()
            }
        }
    }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            viewModel.onPickResult(uri?.toString())
            if (uri == null) cameraCancelled = true
        }
    val openPicker = {
        if (viewModel.startPick()) {
            try {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            } catch (_: ActivityNotFoundException) {
                viewModel.onPickResult(null)
                cameraCancelled = true
            }
        }
    }
    val recognition = uiState.recognition
    val message = uiState.message
    GTheme {
        when {
            recognition != null ->
                GMealPhotoConfirmContent(
                    recognition,
                    uiState.preview,
                    onBack,
                    onSaved,
                    confirmViewModel,
                    foodSearchViewModel,
                    modifier,
                    viewModel::retake,
                    source,
                )
            message != null ->
                MealPhotoErrorScreen(
                    message = message,
                    onRetry = viewModel::retry,
                    onRetake = viewModel::retake,
                    onClose = onBack,
                    modifier = modifier,
                    source = source,
                )
            uiState.status == MealPhotoStatus.READING || uiState.status == MealPhotoStatus.UPLOADING ->
                MealPhotoRecognizingScreen(preview = uiState.preview, onClose = onBack, modifier = modifier)
            else -> {
                // 처음 들어왔거나 다시 찍기를 눌러 상태가 비었다. 카메라가 화면을 덮을 때까지 바탕만 둔다
                if (uiState.needsCamera && !cameraCancelled) {
                    LaunchedEffect(Unit) { if (source == MealPhotoSource.GALLERY) openPicker() else openCamera() }
                }
                Box(modifier.fillMaxSize().background(GTheme.colors.background))
            }
        }
    }
}

/** 확인 화면 전용 검색 ViewModel의 키. 같은 목적지에서 사진·확인 ViewModel과 따로 만든다 */
private const val FOOD_SEARCH_KEY = "meal-photo-food-search"
