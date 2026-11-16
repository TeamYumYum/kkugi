package com.nyamnyam.feature.meal.ui.mealentry

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.nyamnyam.designsystem.g.GBadgeEarnedSheet
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.data.SavedMeal
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 저장에 성공한 뒤 이번 저장으로 받은 배지를 하나씩 시트로 알리고(REQ-GROWTH-08, S15P31E101-590), 다 닫으면 [onFinished]를 부른다.
 * 받은 배지가 없으면 바로 [onFinished]를 부른다. 시안에는 저장 완료 화면이 없어(S15P31E101-567) 저장한 화면 위에 시트를 띄운다.
 * 시안 G1도 "받은 순간 시트로 알린다"고 정한다. 몇 번째 배지까지 보였는지는 회전과 프로세스 복원 뒤에도 이어진다.
 */
@Composable
internal fun MealSavedBadges(
    savedMeal: SavedMeal,
    onFinished: () -> Unit,
) {
    var badgeIndex by rememberSaveable(savedMeal.id) { mutableIntStateOf(0) }
    val finish by rememberUpdatedState(onFinished)
    val badge = savedMeal.newBadges.getOrNull(badgeIndex)
    if (badge == null) {
        LaunchedEffect(savedMeal.id) { finish() }
        return
    }
    GTheme {
        key(badgeIndex) {
            GBadgeEarnedSheet(
                title = "${badge.name} 배지를 받았어요",
                description = badge.description,
                earnedOn = earnedOnText(badge.earnedAt),
                onDismiss = { badgeIndex++ },
                badgeCode = badge.code,
            )
        }
    }
}

/** 배지를 받은 날 `11월 9일`. 서버 값을 읽지 못하면 표시하지 않는다 */
private fun earnedOnText(earnedAt: String): String? =
    runCatching { OffsetDateTime.parse(earnedAt).format(DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN)) }.getOrNull()
