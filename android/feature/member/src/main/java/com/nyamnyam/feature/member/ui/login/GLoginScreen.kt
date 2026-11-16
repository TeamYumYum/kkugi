package com.nyamnyam.feature.member.ui.login

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.member.R
import com.nyamnyam.feature.member.data.model.SocialProvider
import com.nyamnyam.feature.member.ui.g.GMemberField

/**
 * S1. 소셜 SDK와 심사용 로그인 콜백을 기존 Route에 연결한다.
 * 위에 앱 이름, 가운데에 홈과 같은 정원 장면과 손 흔드는 꾸기, 아래 크림색 판에 단추를 둔다(S15P31E101-708).
 * 심사용 로그인은 일반 사용자 눈에 덜 띄게 약관 아래 작은 밑줄 글자로 둔다.
 */
@Composable
internal fun GLoginScreen(
    uiState: LoginUiState,
    onKakaoClick: () -> Unit,
    onGoogleClick: () -> Unit,
    onReviewLogin: (String, String) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    var review by rememberSaveable { mutableStateOf(false) }
    Column(modifier.fillMaxSize().background(LoginSky)) {
        LoginTitle(Modifier.fillMaxWidth().padding(top = 48.dp, bottom = GTheme.spacing.small))
        LoginGarden(Modifier.fillMaxWidth().weight(1f))
        Column(
            Modifier
                .fillMaxWidth()
                .background(LoginPanel)
                .padding(horizontal = GTheme.spacing.gutter)
                .padding(bottom = GTheme.spacing.gutter),
            verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            GText(LoginTexts.HEADLINE, style = GTheme.typography.section, color = LoginInk, textAlign = TextAlign.Center)
            uiState.recentProvider?.let {
                GText("${if (it == SocialProvider.KAKAO) "카카오" else "Google"} · ${LoginTexts.RECENT}", color = GTheme.colors.muted)
            }
            GButton(
                if (uiState.signingIn == SocialProvider.KAKAO) "로그인하는 중" else "카카오로 시작하기",
                onKakaoClick,
                Modifier.fillMaxWidth(),
                enabled = !uiState.isBusy,
                containerColor = GTheme.colors.kakao,
                contentColor = GTheme.colors.kakaoInk,
                leadingIcon = { Image(painterResource(R.drawable.member_kakao_symbol), null, Modifier.size(18.dp)) },
            )
            GButton(
                if (uiState.signingIn == SocialProvider.GOOGLE) "로그인하는 중" else "Google로 시작하기",
                onGoogleClick,
                Modifier.fillMaxWidth(),
                enabled = !uiState.isBusy,
                tone = GButtonTone.Outline,
                leadingIcon = { Image(painterResource(R.drawable.member_google_g_logo), null, Modifier.size(18.dp)) },
            )
            GText(LoginTexts.TERMS, color = GTheme.colors.muted, style = GTheme.typography.caption, textAlign = TextAlign.Center)
            GText(
                if (uiState.reviewSigningIn) LoginTexts.REVIEW_SIGNING_IN else LoginTexts.REVIEW_LINK,
                Modifier
                    .clickable(enabled = !uiState.isBusy, role = Role.Button) { review = true }
                    .padding(horizontal = GTheme.spacing.gap, vertical = GTheme.spacing.small),
                color = GTheme.colors.muted,
                style = GTheme.typography.caption.copy(textDecoration = TextDecoration.Underline),
            )
        }
        SnackbarHost(snackbarHostState)
    }
    if (review) {
        GReviewLoginDialog(
            onDismiss = { review = false },
            onSubmit = { id, password ->
                review = false
                onReviewLogin(id, password)
            },
        )
    }
}

/** 앱 이름과 부제 */
@Composable
private fun LoginTitle(modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        GText(LoginTexts.APP_NAME, style = GTheme.typography.hero, color = LoginInk)
        GText(LoginTexts.APP_TAGLINE, color = LoginInkSoft)
    }
}

/**
 * 홈과 같은 정원 그림. 넓은 그림을 높이에 맞춰 가운데를 잘라 쓰고, 길 위에 꾸기를 세운다.
 * 아래쪽은 크림색 판으로 자연스럽게 이어지도록 그라데이션을 덮는다
 */
@Composable
private fun LoginGarden(modifier: Modifier) {
    Box(modifier.clipToBounds()) {
        Image(
            painterResource(R.drawable.member_login_garden_back),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            alignment = Alignment.BottomCenter,
        )
        GCharacter(
            "wave",
            Modifier.align(Alignment.BottomCenter).padding(bottom = 36.dp).size(220.dp),
            contentDescription = LoginTexts.KKUGI_WAVING,
        )
        Image(
            painterResource(R.drawable.member_login_garden_front),
            contentDescription = null,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(64.dp),
            contentScale = ContentScale.Crop,
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(72.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, LoginPanel))),
        )
    }
}

/** 정원 그림 위쪽 하늘색(그림 위 가장자리에서 뽑은 값)과 아래 판 색 */
private val LoginSky = Color(0xFFF5E8D9)
private val LoginPanel = Color(0xFFFAF5EC)
private val LoginInk = Color(0xFF3B3A2A)
private val LoginInkSoft = Color(0xFF6B6650)

@Composable
private fun GReviewLoginDialog(
    onDismiss: () -> Unit,
    onSubmit: (String, String) -> Unit,
) {
    var id by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { GText(LoginTexts.REVIEW_TITLE, style = GTheme.typography.section) },
        text = {
            GReviewLoginFields(id, { id = it }, password, { password = it })
        },
        confirmButton = {
            GButton(
                LoginTexts.REVIEW_CONFIRM,
                { onSubmit(id, password) },
                enabled = id.isNotBlank() && password.isNotEmpty(),
            )
        },
        dismissButton = { GButton("취소", onDismiss, tone = GButtonTone.Outline) },
        containerColor = GTheme.colors.surface,
    )
}

/** 심사용 로그인 대화상자의 안내와 입력 칸. 안내와 칸 사이에 간격을 둔다 */
@Composable
internal fun GReviewLoginFields(
    id: String,
    onIdChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap)) {
        // 글자 단위 기본 줄바꿈은 "비밀번호 / 를"처럼 조사를 떼어 놓는다. 어절 단위로 끊는다(S15P31E101-701)
        GText(
            LoginTexts.REVIEW_DESCRIPTION,
            style =
                GTheme.typography.body.copy(
                    lineBreak = LineBreak.Paragraph.copy(wordBreak = LineBreak.WordBreak.Phrase),
                    localeList = LocaleList("ko-KR"),
                ),
        )
        GMemberField(
            LoginTexts.REVIEW_ID,
            id,
            onIdChange,
            modifier = Modifier.testTag(REVIEW_ID_FIELD_TAG),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
        )
        GMemberField(
            LoginTexts.REVIEW_PASSWORD,
            password,
            onPasswordChange,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = PasswordVisualTransformation(),
        )
    }
}

/** 아이디 칸(이름표 포함)의 테스트 표시. 안내와의 간격을 잰다 */
internal const val REVIEW_ID_FIELD_TAG = "reviewIdField"
