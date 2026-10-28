package com.nyamnyam.feature.member.ui.my

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import com.nyamnyam.feature.member.data.model.ProfileAvatar
import com.nyamnyam.designsystem.R as DesignR

/** 꾸기 정면 그림(`kkugi_character_front.png`, 152 × 209)의 가로세로 비율 */
private const val CHARACTER_ASPECT_RATIO = 152f / 209f

/** 원 지름에 대한 정면 그림 높이 비율. 몸 전체 그림이 원 안에 잘리지 않고 들어간다 */
private const val CHARACTER_HEIGHT_RATIO = 0.8f

/** 원 지름에 대한 얼굴 그림 너비 비율. 얼굴은 가로로 길어서 너비로 맞춘다 */
private const val FACE_WIDTH_RATIO = 0.78f

/**
 * 프로필 사진 자리의 꾸기 그림(화면 설계 `nyamFace`, Q-MEMBER-14). 연한 초록 원 안에 회원이 고른 그림을 가운데에 둔다.
 * 화면 낭독기는 그림 이름("웃는 꾸기" 등)으로 읽는다(규격 7.5). [contentDescription]에 null을 넘기면 감싼 단추가 대신 읽는다.
 */
@Composable
internal fun KkugiAvatar(
    avatar: ProfileAvatar,
    size: Dp,
    modifier: Modifier = Modifier,
    contentDescription: String? = MyTexts.avatarName(avatar),
) {
    Box(
        modifier = modifier.size(size).clip(CircleShape).background(KkugiTheme.colors.bgPositiveWeak),
        contentAlignment = Alignment.Center,
    ) {
        val painter = painterResource(avatarDrawable(avatar))
        if (avatar == ProfileAvatar.FRONT) {
            Image(
                painter = painter,
                contentDescription = contentDescription,
                modifier = Modifier.height(size * CHARACTER_HEIGHT_RATIO).aspectRatio(CHARACTER_ASPECT_RATIO),
            )
        } else {
            Image(
                painter = painter,
                contentDescription = contentDescription,
                modifier = Modifier.width(size * FACE_WIDTH_RATIO),
            )
        }
    }
}

/** 그림마다 다른 그림 파일. 테스트가 8종이 모두 다른 파일인지 확인한다 */
@DrawableRes
internal fun avatarDrawable(avatar: ProfileAvatar): Int =
    when (avatar) {
        ProfileAvatar.FRONT -> DesignR.drawable.kkugi_character_front
        ProfileAvatar.IDLE -> DesignR.drawable.kkugi_face_idle
        ProfileAvatar.SMILE -> DesignR.drawable.kkugi_face_smile
        ProfileAvatar.SPARK -> DesignR.drawable.kkugi_face_spark
        ProfileAvatar.WINK -> DesignR.drawable.kkugi_face_wink
        ProfileAvatar.WOW -> DesignR.drawable.kkugi_face_wow
        ProfileAvatar.CALM -> DesignR.drawable.kkugi_face_calm
        ProfileAvatar.CURIOUS -> DesignR.drawable.kkugi_face_curious
    }

@Preview(showBackground = true)
@Composable
private fun KkugiAvatarPreview() {
    KkugiTheme {
        KkugiAvatar(avatar = ProfileAvatar.SMILE, size = 88.dp)
    }
}
