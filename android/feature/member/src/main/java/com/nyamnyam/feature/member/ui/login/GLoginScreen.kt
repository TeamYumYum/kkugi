package com.nyamnyam.feature.member.ui.login

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GGridBackground
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.member.R
import com.nyamnyam.feature.member.data.model.SocialProvider
import com.nyamnyam.feature.member.ui.g.GMemberField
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
        GGridBackground(Modifier.fillMaxWidth().height(330.dp)) {
            GCharacter("wave", Modifier.size(230.dp).align(Alignment.Center), contentDescription = null)
        }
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
            androidx.compose.foundation.layout.Column(Modifier.verticalScroll(rememberScrollState())) {
                GText(LoginTexts.REVIEW_DESCRIPTION)
                GMemberField(LoginTexts.REVIEW_ID, id, { id = it }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii))
                GMemberField(
                    LoginTexts.REVIEW_PASSWORD,
                    password,
                    { password = it },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    visualTransformation = PasswordVisualTransformation(),
                )
            }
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
