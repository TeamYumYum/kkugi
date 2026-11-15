package com.nyamnyam.feature.member.ui.login

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.member.R
import com.nyamnyam.feature.member.data.model.SocialProvider
import com.nyamnyam.feature.member.ui.g.GMemberField
import com.nyamnyam.feature.member.ui.g.GMemberHero
import com.nyamnyam.feature.member.ui.g.GMemberPage

/** S1. 소셜 SDK와 심사용 로그인 콜백을 기존 Route에 연결한다. */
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
    GMemberPage(
        modifier,
        snackbarHostState = snackbarHostState,
        footer = {
            uiState.recentProvider?.let { GText("${if (it == SocialProvider.KAKAO) "카카오" else "Google"} · ${LoginTexts.RECENT}") }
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
            GText(LoginTexts.TERMS, color = GTheme.colors.muted, style = GTheme.typography.caption)
            GButton(
                if (uiState.reviewSigningIn) "테스트 계정으로 로그인하는 중" else LoginTexts.REVIEW_LINK,
                { review = true },
                Modifier.fillMaxWidth(),
                enabled = !uiState.isBusy,
                tone = GButtonTone.Outline,
            )
        },
    ) {
        GMemberHero("wave", height = 330.dp, characterSize = 280.dp)
        GText("꾸준히 기록하는 뻐꾸기", color = GTheme.colors.muted)
        GText("찍기만 하면\n꾸기가 기록해 둘게요", style = GTheme.typography.hero)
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
