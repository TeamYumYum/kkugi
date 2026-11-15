package com.nyamnyam.feature.member.ui.my

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiAppBar
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonSize
import com.nyamnyam.designsystem.component.KkugiButtonVariant
import com.nyamnyam.designsystem.component.KkugiCard
import com.nyamnyam.designsystem.component.KkugiCardStyle
import com.nyamnyam.designsystem.component.KkugiDivider
import com.nyamnyam.designsystem.component.KkugiListHeader
import com.nyamnyam.designsystem.component.KkugiListItem
import com.nyamnyam.designsystem.component.KkugiSkeleton
import com.nyamnyam.designsystem.component.KkugiSnackbarHost
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.member.data.model.ActivityLevel
import com.nyamnyam.feature.member.data.model.Gender
import com.nyamnyam.feature.member.data.model.HealthGoal
import com.nyamnyam.feature.member.data.model.MemberProfile
import com.nyamnyam.feature.member.ui.onboarding.OnboardingTexts
import com.nyamnyam.feature.member.ui.profile.ProfileTexts
import java.math.BigDecimal
import java.time.LocalDate

/** 목록 앞 아이콘 크기(규격 3.7 목록 줄) */
private val LIST_ICON_SIZE = 22.dp

/** 닉네임 앞 꾸기 그림 지름(화면 설계 my) */
private val AVATAR_SIZE = 64.dp

/** 스낵바 좌우·아래 여백 */
private val SNACKBAR_PADDING = 8.dp

/**
 * 마이 화면이 받는 사용자 동작.
 *
 * @property onEditProfile 머리 카드를 눌렀다. 그림·닉네임 수정으로 간다
 * @property onEditBody "목표·신체 정보" 카드를 눌렀다. 건강 목표와 신체 정보 수정으로 간다. 없으면 그 카드는 값만 보이고 눌리지 않는다(S15P31E101-624)
 * @property onOpenTargetCalorie "목표 칼로리" 줄을 눌렀다. Coaching의 목표 칼로리 화면으로 간다. 없으면 그 줄은 값만 보이고 눌리지 않는다(S15P31E101-604)
 */
class MyActions(
    val onEditProfile: () -> Unit = {},
    val onOpenWeightRecords: () -> Unit = {},
    val onOpenTargetCalorie: (() -> Unit)? = null,
    val onEditBody: (() -> Unit)? = null,
    val onRetryLoad: () -> Unit = {},
    val onLogout: () -> Unit = {},
    val onWithdraw: () -> Unit = {},
)

/**
 * 상태와 콜백만 받는 무상태 화면. ViewModel은 받지 않는다(규칙 screen-no-viewmodel-param).
 * 상태 수집과 일회성 이벤트 처리는 [MyRoute]가 맡는다.
 *
 * 화면 설계 my에서 Member 자료로 그릴 수 있는 부분만 둔다. 설정·알림·워치 연결·고객센터·약관은 MVP1에서 뺀다. 앱바 "마이", 닉네임과 "프로필 수정", 목표·하루 목표·몸무게 요약(하루 목표는 값 없이 자리만),
 * "내 정보" 목록, 로그아웃, 탈퇴 입구(S15P31E101-286 설계 결정 1), 버전이다. 탭 루트 화면이라 앱바에 뒤로가 없다(규격 6.2). 프로필 사진 자리에는 고정 꾸기 그림을 둔다(Q-MEMBER-14).
 * 프로필을 불러오지 못해도 로그아웃과 버전은 보인다.
 *
 * @param versionName 아래에 보여 줄 앱 버전. :app이 넘긴다
 */
@Composable
fun MyScreen(
    uiState: MyUiState,
    versionName: String,
    actions: MyActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    Box(modifier = modifier.fillMaxSize().background(KkugiTheme.colors.bgLayerDefault)) {
        Column(modifier = Modifier.fillMaxSize()) {
            KkugiAppBar(title = MyTexts.TITLE)
            Column(modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
                val profile = uiState.profile
                when {
                    profile != null ->
                        ProfileSummary(
                            profile = profile,
                            latestWeightKg = uiState.latestWeightKg,
                            dailyTargetKcal = uiState.dailyTargetKcal,
                            onEditProfile = actions.onEditProfile,
                            onOpenWeightRecords = actions.onOpenWeightRecords,
                        )
                    uiState.status == MyStatus.LOAD_FAILED -> LoadFailed(onRetry = actions.onRetryLoad)
                    else -> Loading()
                }
                KkugiDivider()
                // 이 화면은 미리보기와 기존 테스트용이다. 실제 마이 화면(GMyScreen)은 로그아웃 확인 대화상자를 거친다(S15P31E101-701). 누르는 동안 다시 누를 수 없다
                KkugiListItem(
                    title = if (uiState.isLoggingOut) MyTexts.LOGGING_OUT else MyTexts.LOGOUT,
                    onClick = actions.onLogout,
                    enabled = !uiState.isLoggingOut && !uiState.loggedOut,
                )
                // 탈퇴는 안내 화면과 확인 대화상자를 거친다(S15P31E101-286 설계 결정 1). 로그아웃 중에는 들어가지 않는다
                KkugiListItem(
                    title = MyTexts.WITHDRAW,
                    onClick = actions.onWithdraw,
                    enabled = !uiState.isLoggingOut && !uiState.loggedOut,
                    showChevron = true,
                )
                Text(
                    text = MyTexts.version(versionName),
                    modifier = Modifier.padding(KkugiTheme.spacing.globalGutter),
                    color = KkugiTheme.colors.fgNeutralSubtle,
                    style = KkugiTheme.typography.t3,
                )
            }
        }
        KkugiSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).padding(SNACKBAR_PADDING),
        )
    }
}

/**
 * 꾸기 그림과 닉네임, "프로필 수정", 요약 상자, "내 정보" 목록. "신체 정보" 아래의 "체중 기록" 줄은 Coaching의 체중 화면으로 가는 입구다(화면 설계 추천안 12,
 * S15P31E101-71). 요약 상자의 몸무게, 신체 정보, 그 줄의 부제는 모두 현재 몸무게([latestWeightKg])다. 프로필의 시작 체중은 쓰지 않는다
 * (S15P31E101-237). 현재 몸무게를 읽지 못했으면 세 곳 모두 "—"다. 하루 목표는 Coaching 계획 값이고, 읽지 못했으면 "—"다(S15P31E101-333).
 */
@Composable
private fun ProfileSummary(
    profile: MemberProfile,
    latestWeightKg: BigDecimal?,
    dailyTargetKcal: Int?,
    onEditProfile: () -> Unit,
    onOpenWeightRecords: () -> Unit,
) {
    val spacing = KkugiTheme.spacing
    val goal = OnboardingTexts.healthGoalTitle(profile.healthGoal)
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = spacing.globalGutter, top = 12.dp, end = spacing.globalGutter, bottom = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KkugiAvatar(avatar = profile.avatar, size = AVATAR_SIZE)
        Text(
            text = profile.nickname,
            modifier = Modifier.weight(1f),
            color = KkugiTheme.colors.fgNeutral,
            style = KkugiTheme.typography.t7.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        KkugiButton(
            text = MyTexts.EDIT_PROFILE,
            onClick = onEditProfile,
            size = KkugiButtonSize.Small,
            variant = KkugiButtonVariant.NeutralWeak,
        )
    }
    KkugiCard(
        modifier = Modifier.fillMaxWidth().padding(start = spacing.globalGutter, end = spacing.globalGutter, bottom = 20.dp),
        style = KkugiCardStyle.Weak,
        contentPadding = PaddingValues(vertical = 16.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            SummaryCell(label = MyTexts.GOAL, value = goal, modifier = Modifier.weight(1f))
            SummaryDivider()
            SummaryCell(
                label = MyTexts.DAILY_TARGET,
                value = MyTexts.dailyTargetKcal(dailyTargetKcal),
                spokenValue = dailyTargetKcal?.let { MyTexts.dailyTargetKcal(it).replace("kcal", "킬로칼로리") } ?: MyTexts.NOT_READY_SPOKEN,
                modifier = Modifier.weight(1f),
            )
            SummaryDivider()
            SummaryCell(
                label = MyTexts.WEIGHT,
                value = MyTexts.weightKg(latestWeightKg),
                spokenValue = if (latestWeightKg == null) MyTexts.WEIGHT_UNAVAILABLE_SPOKEN else null,
                modifier = Modifier.weight(1f),
            )
        }
    }
    KkugiDivider()
    KkugiListHeader(text = MyTexts.MY_INFO)
    KkugiListItem(
        title = MyTexts.EDIT_GOAL,
        detail = goal,
        prefix = { KkugiIcon(KkugiIcons.flag, contentDescription = null, size = LIST_ICON_SIZE) },
        showChevron = true,
        onClick = onEditProfile,
    )
    KkugiListItem(
        title = MyTexts.BODY_INFO,
        detail = MyTexts.bodySummary(profile.heightCm, latestWeightKg),
        modifier = Modifier.weightUnavailableSemantics(latestWeightKg),
        prefix = { KkugiIcon(KkugiIcons.person, contentDescription = null, size = LIST_ICON_SIZE) },
        showChevron = true,
        onClick = onEditProfile,
    )
    KkugiListItem(
        title = MyTexts.WEIGHT_RECORDS,
        detail = MyTexts.weightKg(latestWeightKg),
        modifier = Modifier.weightUnavailableSemantics(latestWeightKg),
        prefix = { KkugiIcon(KkugiIcons.needleScale, contentDescription = null, size = LIST_ICON_SIZE) },
        showChevron = true,
        onClick = onOpenWeightRecords,
    )
}

/** 현재 몸무게를 읽지 못해 "—"를 보일 때, 스크린 리더가 그 뜻을 함께 읽게 한다. 줄의 누르기 동작은 그대로 둔다 */
private fun Modifier.weightUnavailableSemantics(latestWeightKg: BigDecimal?): Modifier =
    if (latestWeightKg == null) semantics { stateDescription = MyTexts.WEIGHT_UNAVAILABLE_SPOKEN } else this

/**
 * 요약 상자 한 칸. 스크린 리더는 "목표, 체중 감량"처럼 이름과 값을 한 번에 읽는다.
 * [spokenValue]가 있으면 화면의 값 대신 그 말로 읽는다. 값이 아직 없는 칸의 "—"를 읽지 않게 할 때 쓴다.
 */
@Composable
private fun SummaryCell(
    label: String,
    value: String,
    modifier: Modifier,
    spokenValue: String? = null,
) {
    val semanticsModifier =
        if (spokenValue == null) {
            Modifier.semantics(mergeDescendants = true) {}
        } else {
            Modifier.clearAndSetSemantics { contentDescription = "$label, $spokenValue" }
        }
    Column(
        modifier = modifier.then(semanticsModifier),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        // 짧은 이름표라 fg-neutral-subtle을 쓴다(규격 7.1 결정 2)
        Text(text = label, color = KkugiTheme.colors.fgNeutralSubtle, style = KkugiTheme.typography.t3)
        Text(
            text = value,
            color = KkugiTheme.colors.fgNeutral,
            style = KkugiTheme.typography.t5.copy(fontWeight = FontWeight.Bold),
            textAlign = TextAlign.Center,
        )
    }
}

/** 요약 칸 사이의 세로선 */
@Composable
private fun SummaryDivider() {
    Box(modifier = Modifier.width(1.dp).fillMaxHeight().background(KkugiTheme.colors.strokeNeutralMuted))
}

/** 프로필을 읽는 중. 닉네임과 요약 상자 자리를 스켈레톤으로 잡고, 스크린 리더에는 "불러오는 중"을 한 번 읽힌다(규격 4장). */
@Composable
private fun Loading() {
    val spacing = KkugiTheme.spacing
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = spacing.globalGutter, top = 12.dp, end = spacing.globalGutter, bottom = 20.dp)
                .semantics { contentDescription = ProfileTexts.LOADING },
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        KkugiSkeleton(modifier = Modifier.size(width = 96.dp, height = 36.dp), shape = RoundedCornerShape(6.dp))
        KkugiSkeleton(modifier = Modifier.fillMaxWidth().height(72.dp))
    }
}

/** 프로필을 읽지 못했을 때 프로필 자리의 안내와 다시 시도 버튼. 아래의 로그아웃은 그대로 쓸 수 있다. */
@Composable
private fun LoadFailed(onRetry: () -> Unit) {
    val spacing = KkugiTheme.spacing
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.globalGutter, vertical = spacing.x6),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = ProfileTexts.LOAD_FAILED,
            color = KkugiTheme.colors.fgNeutralMuted,
            style = KkugiTheme.typography.t5,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(spacing.x3))
        KkugiButton(text = ProfileTexts.RETRY, onClick = onRetry, variant = KkugiButtonVariant.NeutralWeak)
    }
}

private val PreviewProfile =
    MemberProfile(
        nickname = "지현",
        healthGoal = HealthGoal.LOSE,
        gender = Gender.FEMALE,
        birthDate = LocalDate.of(1998, 3, 14),
        heightCm = BigDecimal("163.00"),
        startWeightKg = BigDecimal("63.00"),
        activityLevel = ActivityLevel.MODERATE,
    )

@Preview(name = "마이", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun MyScreenPreview() {
    KkugiTheme {
        MyScreen(
            uiState =
                MyUiState(
                    status = MyStatus.READY,
                    profile = PreviewProfile,
                    latestWeightKg = BigDecimal("61.40"),
                    dailyTargetKcal = 1850,
                ),
            versionName = "0.1.0",
            actions = MyActions(),
        )
    }
}

@Preview(name = "마이 · 불러오는 중", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun MyScreenLoadingPreview() {
    KkugiTheme {
        MyScreen(uiState = MyUiState(), versionName = "0.1.0", actions = MyActions())
    }
}

@Preview(name = "마이 · 불러오기 실패", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun MyScreenLoadFailedPreview() {
    KkugiTheme {
        MyScreen(uiState = MyUiState(status = MyStatus.LOAD_FAILED), versionName = "0.1.0", actions = MyActions())
    }
}
