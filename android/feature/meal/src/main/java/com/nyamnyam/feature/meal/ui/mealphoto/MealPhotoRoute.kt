package com.nyamnyam.feature.meal.ui.mealphoto

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * 시스템 카메라(원본 해상도를 앱 캐시 파일에 저장)와 시스템 사진 선택기로 사진을 받는다. 둘 다 앱의 권한 선언이나 요청이 필요 없다.
 * 썸네일만 돌려주는 TakePicturePreview는 인식에 쓸 해상도가 아니라 쓰지 않는다.
 */
@Composable
fun MealPhotoRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MealPhotoViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture(), viewModel::onCaptureResult)
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            viewModel.onPhotoPicked(uri?.toString())
        }
    MealPhotoScreen(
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
