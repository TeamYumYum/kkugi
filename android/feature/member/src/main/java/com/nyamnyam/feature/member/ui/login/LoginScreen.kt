package com.nyamnyam.feature.member.ui.login

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiAlertDialog
import com.nyamnyam.designsystem.component.KkugiBadge
import com.nyamnyam.designsystem.component.KkugiBadgeTone
import com.nyamnyam.designsystem.component.KkugiBadgeVariant
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonSize
import com.nyamnyam.designsystem.component.KkugiButtonVariant
import com.nyamnyam.designsystem.component.KkugiSnackbarHost
import com.nyamnyam.designsystem.component.KkugiTextField
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.member.R
import com.nyamnyam.feature.member.data.model.SocialProvider

// 아래 색은 각 사 로그인 버튼 가이드가 정한 값이다. 꾸기 디자인 토큰이 아니므로 이 화면 안에서만 이름을 붙여 쓴다.

/** 카카오 로그인 디자인 가이드: 컨테이너 #FEE500, 레이블 #000000 85% */
private val KAKAO_CONTAINER = Color(0xFFFEE500)
private val KAKAO_LABEL = Color(0xD9000000)

/** Google 브랜딩 가이드 Light 테마: 채움 #FFFFFF, 안쪽 테두리 1px #747775, 글자 #1F1F1F */
private val GOOGLE_CONTAINER = Color(0xFFFFFFFF)
private val GOOGLE_STROKE = Color(0xFF747775)
private val GOOGLE_LABEL = Color(0xFF1F1F1F)

/** 로그인 버튼 높이. 하단 주 버튼(large)과 같다(규격 3.7) */
private val BUTTON_HEIGHT = 52.dp

/** 버튼 안 로고 크기 */
private val LOGO_SIZE = 18.dp

/** 꾸기 그림 자리(화면 설계 `nyam(128)`). 캐릭터 부품이 생기기 전까지 연한 주황 원과 아이콘으로 둔다(플랜 Q4) */
private val CHARACTER_SLOT_SIZE = 128.dp
private val CHARACTER_ICON_SIZE = 56.dp

/** "최근 로그인" 배지가 버튼 위로 올라오는 정도(화면 설계 `.recent { top:-10px; right:14px }`) */
private val RECENT_BADGE_OFFSET_Y = (-10).dp
private val RECENT_BADGE_END = 14.dp

/** 버튼 안 진행 표시 크기와 두께 */
private val PROGRESS_SIZE = 18.dp
private val PROGRESS_STROKE = 2.dp

/**
 * 상태와 콜백만 받는 무상태 화면. ViewModel은 받지 않는다(규칙 screen-no-viewmodel-param).
 * 화면 설계 `login`을 따른다. 꾸기 그림, 제목, 설명을 가운데에 두고, 아래에 카카오·구글 버튼과 약관 안내를 둔다.
 * 로그인 중에는 두 버튼을 모두 막고 누른 버튼에 진행 표시를 띄운다.
 * 약관 안내 아래의 "테스트 계정으로 로그인"은 Play 심사원용이다. 누르면 아이디·비밀번호 대화상자가 열린다(S15P31E101-312).
 */
@Composable
fun LoginScreen(
    uiState: LoginUiState,
    onKakaoClick: () -> Unit,
    onGoogleClick: () -> Unit,
    onReviewLogin: (loginId: String, password: String) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    val spacing = KkugiTheme.spacing
    val colors = KkugiTheme.colors
    val typography = KkugiTheme.typography
    var reviewDialogOpen by rememberSaveable { mutableStateOf(false) }
    BoxWithConstraints(modifier = modifier.fillMaxSize().background(colors.bgLayerDefault)) {
        // 세로 화면에서는 꾸기 영역을 가운데에, 버튼을 바닥에 둔다. 가로 화면처럼 높이가 모자라면 전체를 스크롤한다
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = maxHeight)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = spacing.globalGutter),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Spacer(modifier = Modifier.height(spacing.x6))
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier.size(CHARACTER_SLOT_SIZE).background(colors.bgBrandWeak, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    KkugiIcon(icon = KkugiIcons.sparkle2Fill, contentDescription = "꾸기", size = CHARACTER_ICON_SIZE, tint = colors.fgBrand)
                }
                Spacer(modifier = Modifier.height(spacing.x6))
                Text(
                    text = LoginTexts.TITLE,
                    modifier = Modifier.semantics { heading() },
                    color = colors.fgNeutral,
                    style = typography.t10.copy(fontWeight = FontWeight.Bold),
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(spacing.x3))
                Text(text = LoginTexts.DESCRIPTION, color = colors.fgNeutralMuted, style = typography.t5, textAlign = TextAlign.Center)
            }
            Column {
                Spacer(modifier = Modifier.height(spacing.x6))
                Column(verticalArrangement = Arrangement.spacedBy(spacing.x2)) {
                    SocialButton(
                        label = LoginTexts.KAKAO,
                        logo = R.drawable.member_kakao_symbol,
                        containerColor = KAKAO_CONTAINER,
                        labelColor = KAKAO_LABEL,
                        strokeColor = null,
                        recent = uiState.recentProvider == SocialProvider.KAKAO,
                        loading = uiState.signingIn == SocialProvider.KAKAO,
                        enabled = !uiState.isBusy,
                        onClick = onKakaoClick,
                    )
                    SocialButton(
                        label = LoginTexts.GOOGLE,
                        logo = R.drawable.member_google_g_logo,
                        containerColor = GOOGLE_CONTAINER,
                        labelColor = GOOGLE_LABEL,
                        strokeColor = GOOGLE_STROKE,
                        recent = uiState.recentProvider == SocialProvider.GOOGLE,
                        loading = uiState.signingIn == SocialProvider.GOOGLE,
                        enabled = !uiState.isBusy,
                        onClick = onGoogleClick,
                    )
                }
                Spacer(modifier = Modifier.height(spacing.x4))
                Text(
                    text = LoginTexts.TERMS,
                    modifier = Modifier.fillMaxWidth(),
                    // 문장이라 약한 회색이 아닌 보조 글자색을 쓴다(규격 7.1)
                    color = colors.fgNeutralMuted,
                    style = typography.t2,
                    textAlign = TextAlign.Center,
                )
                KkugiButton(
                    text = LoginTexts.REVIEW_LINK,
                    onClick = { reviewDialogOpen = true },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    size = KkugiButtonSize.Medium,
                    variant = KkugiButtonVariant.Ghost,
                    enabled = !uiState.isBusy,
                    loading = uiState.reviewSigningIn,
                )
                Spacer(modifier = Modifier.height(spacing.x4))
            }
        }
        if (reviewDialogOpen) {
            ReviewLoginDialog(
                onDismiss = { reviewDialogOpen = false },
                onSubmit = { loginId, password ->
                    reviewDialogOpen = false
                    onReviewLogin(loginId, password)
                },
            )
        }
        KkugiSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).padding(start = spacing.x2, end = spacing.x2, bottom = spacing.x6),
        )
    }
}

/**
 * 심사용 테스트 계정 입력 대화상자. 두 칸이 모두 차야 로그인한다. 비밀번호는 가려서 보이고, 화면이 다시 만들어지면 비밀번호만 다시 넣는다.
 */
@Composable
private fun ReviewLoginDialog(
    onDismiss: () -> Unit,
    onSubmit: (loginId: String, password: String) -> Unit,
) {
    var loginId by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    KkugiAlertDialog(
        title = LoginTexts.REVIEW_TITLE,
        onDismissRequest = onDismiss,
        confirmText = LoginTexts.REVIEW_CONFIRM,
        onConfirm = { if (loginId.isNotBlank() && password.isNotEmpty()) onSubmit(loginId, password) },
        description = LoginTexts.REVIEW_DESCRIPTION,
        destructive = false,
    ) {
        KkugiTextField(
            value = loginId,
            onValueChange = { loginId = it },
            label = LoginTexts.REVIEW_ID,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next, autoCorrectEnabled = false),
        )
        KkugiTextField(
            value = password,
            onValueChange = { password = it },
            label = LoginTexts.REVIEW_PASSWORD,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            visualTransformation = PasswordVisualTransformation(),
        )
    }
}

/**
 * 소셜 로그인 버튼. 각 사 가이드의 색과 로고를 그대로 쓴다. 로고는 꾸며 주는 그림이라 읽지 않고 글자를 읽는다.
 * [recent]면 오른쪽 위에 "최근 로그인" 배지를 붙인다(화면 설계 `.recent`).
 */
@Composable
private fun SocialButton(
    label: String,
    @DrawableRes logo: Int,
    containerColor: Color,
    labelColor: Color,
    strokeColor: Color?,
    recent: Boolean,
    loading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(KkugiTheme.radius.r3)
    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .alpha(if (enabled || loading) 1f else DISABLED_ALPHA)
                    .fillMaxWidth()
                    .height(BUTTON_HEIGHT)
                    .clip(shape)
                    .background(containerColor)
                    .then(if (strokeColor != null) Modifier.border(1.dp, strokeColor, shape) else Modifier)
                    .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (loading) {
                CircularProgressIndicator(modifier = Modifier.size(PROGRESS_SIZE), color = labelColor, strokeWidth = PROGRESS_STROKE)
            } else {
                Image(painter = painterResource(logo), contentDescription = null, modifier = Modifier.size(LOGO_SIZE))
            }
            Spacer(modifier = Modifier.size(KkugiTheme.spacing.x2))
            Text(text = label, color = labelColor, style = KkugiTheme.typography.t5.copy(fontWeight = FontWeight.Bold))
        }
        if (recent) {
            KkugiBadge(
                text = LoginTexts.RECENT,
                modifier = Modifier.align(Alignment.TopEnd).offset(x = -RECENT_BADGE_END, y = RECENT_BADGE_OFFSET_Y),
                tone = KkugiBadgeTone.Brand,
                variant = KkugiBadgeVariant.Solid,
            )
        }
    }
}

/** 로그인 중 다른 버튼의 흐림 정도 */
private const val DISABLED_ALPHA = 0.5f

@Preview(name = "로그인", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun LoginScreenPreview() {
    KkugiTheme {
        LoginScreen(
            uiState = LoginUiState(recentProvider = SocialProvider.KAKAO),
            onKakaoClick = {},
            onGoogleClick = {},
            onReviewLogin = { _, _ -> },
        )
    }
}

@Preview(name = "로그인 중", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun LoginScreenSigningInPreview() {
    KkugiTheme {
        LoginScreen(
            uiState = LoginUiState(signingIn = SocialProvider.GOOGLE),
            onKakaoClick = {},
            onGoogleClick = {},
            onReviewLogin = { _, _ -> },
        )
    }
}
