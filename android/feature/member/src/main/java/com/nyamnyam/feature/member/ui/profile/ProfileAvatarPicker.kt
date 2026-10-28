package com.nyamnyam.feature.member.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiRadius
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.member.data.model.ProfileAvatar
import com.nyamnyam.feature.member.ui.my.KkugiAvatar
import com.nyamnyam.feature.member.ui.my.MyTexts

/** 그림 오른쪽 아래 연필 표시의 지름과 아이콘 크기 */
private val EDIT_BADGE_SIZE = 28.dp

private val EDIT_BADGE_ICON_SIZE = 16.dp

/** 고르기 시트의 그림 지름과 한 줄의 개수 */
private val OPTION_AVATAR_SIZE = 64.dp

private const val OPTIONS_PER_ROW = 4

/** 고른 그림의 테두리 두께 */
private val SELECTED_BORDER = 3.dp

/**
 * 프로필 수정 맨 위의 그림 단추. 누르면 그림 고르기 시트를 연다(Q-MEMBER-14). 오른쪽 아래에 연필 표시를 둔다.
 * 화면 낭독기는 "프로필 그림 바꾸기, 지금 웃는 꾸기"처럼 하는 일과 지금 그림을 함께 읽는다.
 */
@Composable
internal fun ProfileAvatarButton(
    avatar: ProfileAvatar,
    size: Dp,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KkugiTheme.colors
    val label = ProfileTexts.avatarButton(MyTexts.avatarName(avatar))
    // 연필 표시가 원 밖으로 걸치므로 단추를 자르지 않고, 누름 효과만 원 크기로 둔다
    Box(
        modifier =
            modifier
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(bounded = false, radius = size / 2),
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                ).semantics(mergeDescendants = true) { contentDescription = label },
    ) {
        KkugiAvatar(avatar = avatar, size = size, contentDescription = null)
        Box(
            modifier =
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(EDIT_BADGE_SIZE)
                    .clip(CircleShape)
                    .background(colors.bgLayerDefault)
                    .border(1.dp, colors.strokeNeutralWeak, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            KkugiIcon(KkugiIcons.pencil, contentDescription = null, size = EDIT_BADGE_ICON_SIZE, tint = colors.fgNeutralMuted)
        }
    }
}

/**
 * 그림 고르기 시트의 본문. 8가지 그림을 4개씩 두 줄로 보이고, 지금 그림에 테두리를 둔다. 선택지는 라디오로 읽힌다.
 * 고르면 [onSelect]를 부른다. 시트를 닫는 일은 부르는 쪽이 한다.
 */
@Composable
internal fun AvatarOptions(
    selected: ProfileAvatar,
    onSelect: (ProfileAvatar) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = KkugiTheme.spacing
    Column(
        modifier = modifier.fillMaxWidth().selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(spacing.x4),
    ) {
        ProfileAvatar.entries.chunked(OPTIONS_PER_ROW).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth()) {
                row.forEach { avatar ->
                    AvatarOption(
                        avatar = avatar,
                        selected = avatar == selected,
                        onClick = { onSelect(avatar) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun AvatarOption(
    avatar: ProfileAvatar,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KkugiTheme.colors
    val ring = if (selected) colors.strokeBrandSolid else Color.Transparent
    // 한 줄을 넷으로 나눈 칸 전체를 누를 수 있게 하고, 긴 이름은 두 줄로 감싼다
    Column(
        modifier =
            modifier
                .clip(RoundedCornerShape(KkugiRadius.r3))
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        KkugiAvatar(
            avatar = avatar,
            size = OPTION_AVATAR_SIZE,
            modifier = Modifier.border(SELECTED_BORDER, ring, CircleShape),
            contentDescription = null,
        )
        Spacer(modifier = Modifier.height(KkugiTheme.spacing.x1))
        Text(
            text = MyTexts.avatarName(avatar),
            color = if (selected) colors.fgBrand else colors.fgNeutralMuted,
            style = KkugiTheme.typography.t2,
            textAlign = TextAlign.Center,
        )
    }
}

@Preview(name = "그림 고르기 시트", showBackground = true, widthDp = 360)
@Composable
private fun AvatarOptionsPreview() {
    KkugiTheme {
        AvatarOptions(selected = ProfileAvatar.SMILE, onSelect = {})
    }
}
