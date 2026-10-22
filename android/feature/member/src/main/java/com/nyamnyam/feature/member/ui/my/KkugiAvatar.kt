package com.nyamnyam.feature.member.ui.my

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.designsystem.R as DesignR

/** 꾸기 그림(`kkugi_character_front.png`, 152 × 209)의 가로세로 비율 */
private const val CHARACTER_ASPECT_RATIO = 152f / 209f

/** 원 지름에 대한 그림 높이 비율. 몸 전체 그림이 원 안에 잘리지 않고 들어간다 */
private const val CHARACTER_HEIGHT_RATIO = 0.8f

/**
 * 프로필 사진 자리의 고정 꾸기 그림(화면 설계 `nyamFace`, Q-MEMBER-14). 연한 초록 원 안에 몸 전체 그림을 가운데에 둔다.
 * 회원이 바꿀 수 없다. 화면 낭독기는 다른 꾸기 그림과 같이 "꾸기"로 읽는다(규격 7.5).
 */
@Composable
internal fun KkugiAvatar(
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.size(size).clip(CircleShape).background(KkugiTheme.colors.bgPositiveWeak),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(DesignR.drawable.kkugi_character_front),
            contentDescription = MyTexts.KKUGI_DESCRIPTION,
            modifier = Modifier.height(size * CHARACTER_HEIGHT_RATIO).aspectRatio(CHARACTER_ASPECT_RATIO),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun KkugiAvatarPreview() {
    KkugiTheme {
        KkugiAvatar(size = 88.dp)
    }
}
