package com.nyamnyam.feature.member.ui.my

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GConfirmDialog
import com.nyamnyam.designsystem.g.GGridBackground
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.member.data.model.MemberProfile
import com.nyamnyam.feature.member.ui.g.GMemberPage
import com.nyamnyam.feature.member.ui.g.GMemberRow
import com.nyamnyam.feature.member.ui.g.gPose
import com.nyamnyam.feature.member.ui.onboarding.OnboardingTexts
import com.nyamnyam.feature.member.ui.profile.ProfileTexts
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId

/** 머리 카드의 꾸기 그림 크기 */
private val HERO_AVATAR = 84.dp

/** 아이콘을 담는 둥근 바탕의 지름 */
private val ICON_BUBBLE = 36.dp

/** 체중 변화 그림의 크기 */
private val SLOPE_WIDTH = 30.dp
private val SLOPE_HEIGHT = 14.dp

private val SEOUL: ZoneId = ZoneId.of("Asia/Seoul")

/**
 * Y1. 위에서부터 나(그림·닉네임), 내 목표(하루 목표·체중), 목표·신체 정보, 배지, 설정 순서로 둔다(S15P31E101-624).
 * 영양 채팅 입구는 마이에 두지 않는다. 화면 설계 2의 Y1′을 따르고, 채팅은 홈에서 연다(S15P31E101-682).
 * 카드마다 목적지가 하나다. 머리 카드는 그림·닉네임 수정, 타일은 Coaching의 목표 칼로리와 체중 화면, 신체 정보 카드는 목표·신체 정보 수정이다.
 * 연필은 고치는 화면, 화살표는 보는 화면으로 간다는 뜻으로만 쓴다. 로그아웃은 확인 대화상자를 열 뿐이라 둘 다 붙이지 않는다.
 * 실제 조회값만 표시하며 미지원 리포트·기기 연결은 노출하지 않는다.
 *
 * @param today 만 나이를 세는 기준 날짜. 테스트가 고정한다
 * @param badgeShelf 받은 배지 미리보기 자리. Growth 것이라 :app이 꽂는다. 없으면 "배지 모음" 줄을 둔다.
 *   둘째 인자는 이 화면의 다른 줄과 같은 잠금 상태다. 로그아웃 중이거나 떠나는 중에는 거짓이다(리뷰 F2)
 * @param notificationsEnabled 기기의 앱 알림이 켜져 있는지. 모르면 null이고 알림 줄에 상태를 쓰지 않는다
 */
@Composable
internal fun GMyScreen(
    uiState: MyUiState,
    versionName: String,
    actions: MyActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onOpenBadges: () -> Unit = {},
    today: LocalDate = remember { LocalDate.now(SEOUL) },
    badgeShelf: (@Composable (Modifier, Boolean) -> Unit)? = null,
    notificationsEnabled: Boolean? = null,
    // 마이는 2026-11-12에 탭에서 빠져 홈에서 쌓여 열린다. 나갈 길이 있어야 한다(S15P31E101-654)
    onBack: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val enabled = !uiState.isLoggingOut && !uiState.loggedOut && uiState.exit == null
    var confirmLogout by rememberSaveable { mutableStateOf(false) }
    GMemberPage(modifier, title = MyTexts.TITLE, onBack = onBack, snackbarHostState = snackbarHostState) {
        val profile = uiState.profile
        when {
            profile != null -> {
                MyHero(profile, enabled, actions.onEditProfile)
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
                ) {
                    DailyTargetTile(uiState.dailyTargetKcal, enabled, actions.onOpenTargetCalorie, Modifier.weight(1f).fillMaxHeight())
                    WeightTile(profile, uiState.latestWeightKg, enabled, actions.onOpenWeightRecords, Modifier.weight(1f).fillMaxHeight())
                }
                BodyCard(profile, today, enabled, actions.onEditBody)
            }
            uiState.status == MyStatus.LOAD_FAILED ->
                GCard(Modifier.fillMaxWidth()) {
                    GText(ProfileTexts.LOAD_FAILED)
                    GButton(ProfileTexts.RETRY, actions.onRetryLoad, enabled = enabled)
                }
            else -> CircularProgressIndicator()
        }
        if (badgeShelf != null) {
            badgeShelf(Modifier.fillMaxWidth(), enabled)
        } else {
            GCard(Modifier.fillMaxWidth()) { GMemberRow(MyTexts.BADGES, enabled = enabled, onClick = onOpenBadges) }
        }
        GCard(Modifier.fillMaxWidth()) {
            GMemberRow(MyTexts.NOTIFICATION_SETTINGS, MyTexts.notificationState(notificationsEnabled), enabled, onClick = {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                )
            })
            // 로그아웃은 확인 대화상자를 거친다(S15P31E101-701). 다른 화면으로 가는 줄처럼 보이지 않게 화살표를 뺀다
            GMemberRow(
                if (uiState.isLoggingOut) MyTexts.LOGGING_OUT else MyTexts.LOGOUT,
                enabled = enabled,
                onClick = { confirmLogout = true },
                showChevron = false,
            )
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            GText(MyTexts.version(versionName), Modifier.weight(1f), color = GTheme.colors.muted, style = GTheme.typography.caption)
            // 탈퇴는 드물고 되돌릴 수 없는 일이라 설정 줄과 같은 무게로 두지 않는다. 안내 화면과 확인을 거친다(REQ-MEMBER-10)
            Box(
                Modifier
                    .heightIn(min = GTheme.spacing.touchTarget)
                    .clickable(enabled = enabled, role = Role.Button, onClick = actions.onWithdraw)
                    .padding(horizontal = GTheme.spacing.small),
                contentAlignment = Alignment.Center,
            ) {
                GText(MyTexts.WITHDRAW, color = GTheme.colors.muted, style = GTheme.typography.label)
            }
        }
    }
    if (confirmLogout && enabled) {
        GConfirmDialog(
            title = MyTexts.LOGOUT_CONFIRM_TITLE,
            message = MyTexts.LOGOUT_CONFIRM_BODY,
            confirmLabel = MyTexts.LOGOUT_CONFIRM,
            onConfirm = {
                confirmLogout = false
                actions.onLogout()
            },
            dismissLabel = MyTexts.LOGOUT_CANCEL,
            onDismiss = { confirmLogout = false },
        )
    }
}

/** 격자 배경 위의 꾸기 그림과 닉네임. 카드 전체가 그림·닉네임 수정으로 간다 */
@Composable
private fun MyHero(
    profile: MemberProfile,
    enabled: Boolean,
    onEdit: () -> Unit,
) {
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(GTheme.radius.card),
        shadowElevation = GTheme.spacing.hairline,
    ) {
        GGridBackground(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onEdit)) {
            Row(
                Modifier.fillMaxWidth().padding(GTheme.spacing.cardPadding),
                horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GCharacter(profile.avatar.gPose(), Modifier.size(HERO_AVATAR), MyTexts.avatarName(profile.avatar))
                GText(profile.nickname, Modifier.weight(1f), style = GTheme.typography.title)
                IconBubble("edit", GTheme.colors.primaryInk, GTheme.colors.surface, MyTexts.EDIT_PROFILE_SPOKEN)
            }
        }
    }
}

/** 하루 목표 칼로리. Coaching의 목표 칼로리 화면으로 간다. 콜백이 없으면 값만 보이고 눌리지 않는다 */
@Composable
private fun DailyTargetTile(
    dailyTargetKcal: Int?,
    enabled: Boolean,
    onOpen: (() -> Unit)?,
    modifier: Modifier,
) {
    StatTile(
        icon = "flame",
        iconTint = GTheme.colors.pink,
        iconBackground = GTheme.colors.pinkSoft,
        label = MyTexts.DAILY_TARGET,
        number = MyTexts.kcalNumber(dailyTargetKcal),
        unit = MyTexts.KCAL,
        numberSpoken = if (dailyTargetKcal == null) MyTexts.NOT_READY_SPOKEN else null,
        onClick = onOpen.takeIf { enabled },
        showChevron = onOpen != null,
        modifier = modifier,
    )
}

/** 지금 체중과 시작 체중 대비 변화. 체중 화면으로 간다 */
@Composable
private fun WeightTile(
    profile: MemberProfile,
    latestWeightKg: BigDecimal?,
    enabled: Boolean,
    onOpen: () -> Unit,
    modifier: Modifier,
) {
    val change = MyTexts.weightChange(profile.startWeightKg, latestWeightKg)
    StatTile(
        icon = "scale",
        iconTint = GTheme.colors.primaryInk,
        iconBackground = GTheme.colors.primarySoft,
        label = MyTexts.WEIGHT_NOW,
        number = MyTexts.weightNumber(latestWeightKg),
        unit = MyTexts.KG,
        numberSpoken = if (latestWeightKg == null) MyTexts.WEIGHT_UNAVAILABLE_SPOKEN else null,
        onClick = onOpen.takeIf { enabled },
        showChevron = true,
        modifier = modifier,
    ) {
        if (change != null) {
            val onTrack = MyTexts.onTrack(profile.healthGoal, change.direction)
            val color = if (onTrack) GTheme.colors.success else GTheme.colors.muted
            Row(
                horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.tiny),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WeightSlope(change.direction, color)
                GText(
                    MyTexts.weightChangeLabel(change),
                    Modifier.semantics { contentDescription = MyTexts.weightChangeSpoken(change) },
                    style = GTheme.typography.label,
                    color = color,
                )
            }
            // 변화의 기준을 값으로 보인다. 같을 때는 윗줄이 이미 말하므로 쓰지 않는다
            if (change.direction != WeightDirection.FLAT) {
                GText(MyTexts.startWeight(profile.startWeightKg), color = GTheme.colors.muted, style = GTheme.typography.caption)
            }
        }
    }
}

/**
 * 아이콘, 이름, 큰 숫자를 세로로 쌓은 타일. 숫자가 주인공이라 단위는 작게 붙인다.
 *
 * @param numberSpoken 값이 없어 "—"를 보일 때 화면 읽기가 대신 읽는 말
 * @param footer 숫자 아래 한 줄. 체중 타일이 변화 그림을 둔다
 */
@Composable
private fun StatTile(
    icon: String,
    iconTint: Color,
    iconBackground: Color,
    label: String,
    number: String,
    unit: String,
    numberSpoken: String?,
    onClick: (() -> Unit)?,
    showChevron: Boolean,
    modifier: Modifier,
    footer: @Composable () -> Unit = {},
) {
    GCard(modifier, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBubble(icon, iconTint, iconBackground)
            Spacer(Modifier.weight(1f))
            if (showChevron) GIcon("chev", null, tint = GTheme.colors.muted)
        }
        GText(label, color = GTheme.colors.muted)
        Row(horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.tiny), verticalAlignment = Alignment.Bottom) {
            GText(
                number,
                if (numberSpoken != null) Modifier.semantics { contentDescription = numberSpoken } else Modifier,
                style = GTheme.typography.number,
            )
            if (numberSpoken == null) {
                GText(unit, Modifier.padding(bottom = GTheme.spacing.tiny), color = GTheme.colors.muted, style = GTheme.typography.label)
            }
        }
        footer()
    }
}

/**
 * 시작 체중(왼쪽 점)에서 지금 체중(오른쪽 점)으로 가는 기울기. 값이 둘뿐이라 방향만 그린다.
 * 자세한 추세는 체중 화면의 그래프가 보인다
 */
@Composable
private fun WeightSlope(
    direction: WeightDirection,
    color: Color,
) {
    val startColor = GTheme.colors.disabled
    Canvas(Modifier.size(SLOPE_WIDTH, SLOPE_HEIGHT)) {
        val radius = size.height / 4.5f
        val top = radius
        val bottom = size.height - radius
        val middle = size.height / 2f
        val (startY, endY) =
            when (direction) {
                WeightDirection.DOWN -> top to bottom
                WeightDirection.UP -> bottom to top
                WeightDirection.FLAT -> middle to middle
            }
        val start = Offset(radius, startY)
        val end = Offset(size.width - radius, endY)
        drawLine(color, start, end, strokeWidth = radius * 0.9f, cap = StrokeCap.Round)
        drawCircle(startColor, radius, start)
        drawCircle(color, radius, end)
    }
}

/**
 * 건강 목표·키·나이·활동량 네 칸. 목표 칼로리를 정하는 값들이다. 카드 전체가 목표·신체 정보 수정으로 간다.
 * 건강 목표를 머리 카드가 아니라 여기에 둔다. 보이는 곳과 고치는 곳이 같아야 하기 때문이다(S15P31E101-624 D4)
 */
@Composable
private fun BodyCard(
    profile: MemberProfile,
    today: LocalDate,
    enabled: Boolean,
    onEdit: (() -> Unit)?,
) {
    GCard(Modifier.fillMaxWidth(), onClick = onEdit.takeIf { enabled }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GText(MyTexts.BODY_CARD, Modifier.weight(1f), style = GTheme.typography.button)
            if (onEdit != null) GIcon("edit", MyTexts.BODY_CARD_EDIT, tint = GTheme.colors.primaryInk)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.gap)) {
            BodyCell("heart", MyTexts.HEALTH_GOAL, OnboardingTexts.healthGoalTitle(profile.healthGoal), Modifier.weight(1f))
            BodyCell("user", MyTexts.HEIGHT, MyTexts.heightCm(profile.heightCm), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.gap)) {
            BodyCell("cal", MyTexts.AGE, MyTexts.age(profile.birthDate, today), Modifier.weight(1f))
            BodyCell("bolt", MyTexts.ACTIVITY, ProfileTexts.activityChip(profile.activityLevel), Modifier.weight(1f))
        }
    }
}

/** 아이콘과 이름, 값 한 칸. 화면 읽기는 "키 163cm"처럼 이름과 값을 이어 읽는다 */
@Composable
private fun BodyCell(
    icon: String,
    label: String,
    value: String,
    modifier: Modifier,
) {
    Row(
        modifier.padding(vertical = GTheme.spacing.tiny).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBubble(icon, GTheme.colors.text, GTheme.colors.neutral)
        Column {
            GText(label, color = GTheme.colors.muted, style = GTheme.typography.caption)
            GText(value, style = GTheme.typography.button)
        }
    }
}

/** 둥근 바탕 위의 아이콘 */
@Composable
private fun IconBubble(
    icon: String,
    tint: Color,
    background: Color,
    contentDescription: String? = null,
) {
    Box(Modifier.size(ICON_BUBBLE).background(background, CircleShape), contentAlignment = Alignment.Center) {
        GIcon(icon, contentDescription, tint = tint)
    }
}
