package com.nyamnyam.feature.meal.ui.mealphoto

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GFootBar
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.ui.MEAL_BODY_TOP
import com.nyamnyam.feature.meal.ui.mealentry.BitmapPhoto
import com.nyamnyam.feature.meal.ui.mealentry.MealPhotoHero

/** M6 `.bd` 항목 간격 16, 사진 170, 꾸기 84, 꾸기·제목·설명 간격 8, 제목 20px, 설명 13px, 버튼 아이콘 18 */
private val PhotoHeight = 170.dp
private val CharacterSize = 84.dp
private val MessageGap = 8.dp
private val TitleSize = 20.sp
private val SearchIconSize = 18.dp
private const val PHOTO_ALPHA = 0.9f

/**
 * M6 인식 실패. 닫기(`x`), 흐린 사진(170), 꾸기 `f-q`와 제목·설명, 아래 `이름으로 찾기`(M5 담기)와 `다시 찍기`.
 * 앨범([MealPhotoSource.GALLERY])으로 들어왔으면 `다시 찍기` 대신 `다시 고르기`라고 쓴다.
 */
@Composable
internal fun MealPhotoFailedScreen(
    preview: Bitmap?,
    onClose: () -> Unit,
    onSearch: () -> Unit,
    onRetake: () -> Unit,
    modifier: Modifier = Modifier,
    source: MealPhotoSource = MealPhotoSource.CAMERA,
) {
    var footHeight by remember { mutableIntStateOf(0) }
    val footHeightDp = with(LocalDensity.current) { footHeight.toDp() }
    Box(modifier.fillMaxSize().background(GTheme.colors.background)) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, top = MEAL_BODY_TOP, bottom = footHeightDp),
            verticalArrangement = Arrangement.spacedBy(GTheme.spacing.medium),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            GAppBar(title = "", onBack = onClose, navigationIcon = "x")
            MealPhotoHero(
                height = PhotoHeight,
                alpha = PHOTO_ALPHA,
                photo = preview?.let { bitmap -> { frame -> BitmapPhoto(bitmap, frame) } },
            )
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(MessageGap),
            ) {
                GCharacter("f-q", Modifier.size(CharacterSize), contentDescription = null)
                GText(
                    "어떤 음식인지 못 찾았어요",
                    style = GTheme.typography.heading.copy(fontSize = TitleSize),
                    textAlign = TextAlign.Center,
                )
                GText(
                    "음식 이름으로 찾으면 이 사진에 붙여서 저장할게요",
                    color = GTheme.colors.muted,
                    textAlign = TextAlign.Center,
                )
            }
        }
        GFootBar(Modifier.align(Alignment.BottomCenter).onSizeChanged { footHeight = it.height }, vertical = true) {
            GButton(
                "이름으로 찾기",
                onSearch,
                leadingIcon = { GIcon("search", null, tint = GTheme.colors.surface, size = SearchIconSize) },
            )
            GButton(source.retakeLabel(), onRetake, tone = GButtonTone.Neutral)
        }
    }
}
