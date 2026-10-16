package com.nyamnyam.designsystem.catalog

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiAlertDialog
import com.nyamnyam.designsystem.component.KkugiAppBar
import com.nyamnyam.designsystem.component.KkugiAppBarIconButton
import com.nyamnyam.designsystem.component.KkugiAppBarTextAction
import com.nyamnyam.designsystem.component.KkugiBadge
import com.nyamnyam.designsystem.component.KkugiBadgeSize
import com.nyamnyam.designsystem.component.KkugiBadgeTone
import com.nyamnyam.designsystem.component.KkugiBadgeVariant
import com.nyamnyam.designsystem.component.KkugiBottomCta
import com.nyamnyam.designsystem.component.KkugiBottomCtaStyle
import com.nyamnyam.designsystem.component.KkugiBottomSheet
import com.nyamnyam.designsystem.component.KkugiBottomTabBar
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonSize
import com.nyamnyam.designsystem.component.KkugiButtonVariant
import com.nyamnyam.designsystem.component.KkugiCallout
import com.nyamnyam.designsystem.component.KkugiCalloutTone
import com.nyamnyam.designsystem.component.KkugiCard
import com.nyamnyam.designsystem.component.KkugiCardStyle
import com.nyamnyam.designsystem.component.KkugiCheckboxMark
import com.nyamnyam.designsystem.component.KkugiDialogLossList
import com.nyamnyam.designsystem.component.KkugiDivider
import com.nyamnyam.designsystem.component.KkugiFoodPhoto
import com.nyamnyam.designsystem.component.KkugiFoodPhotoState
import com.nyamnyam.designsystem.component.KkugiListHeader
import com.nyamnyam.designsystem.component.KkugiListItem
import com.nyamnyam.designsystem.component.KkugiOnboardingProgress
import com.nyamnyam.designsystem.component.KkugiPageBanner
import com.nyamnyam.designsystem.component.KkugiProgressBar
import com.nyamnyam.designsystem.component.KkugiProgressRing
import com.nyamnyam.designsystem.component.KkugiSectionHeader
import com.nyamnyam.designsystem.component.KkugiSectionLabel
import com.nyamnyam.designsystem.component.KkugiSkeleton
import com.nyamnyam.designsystem.component.KkugiSnackbar
import com.nyamnyam.designsystem.component.KkugiSnackbarTone
import com.nyamnyam.designsystem.component.KkugiStackedBar
import com.nyamnyam.designsystem.component.KkugiSwitch
import com.nyamnyam.designsystem.component.KkugiTab
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme

/** 카탈로그의 카드·안내·화면 틀 절. 대화상자와 바텀시트는 버튼으로 연다 */
@Composable
internal fun DisplaySections() {
    Section("앱바") { AppBars() }
    Section("온보딩 진행 막대, 섹션 라벨") { ProgressAndLabels() }
    Section("카드") { Cards() }
    Section("목록") { Lists() }
    Section("음식 사진 칸") { FoodPhotos() }
    Section("배지") { Badges() }
    Section("안내 상자, 페이지 배너") { Callouts() }
    Section("진행 막대, 누적 막대, 링") { Progresses() }
    Section("스켈레톤") { Skeletons() }
    Section("스낵바") { Snackbars() }
    Section("대화상자, 바텀시트") { Overlays() }
    Section("하단 고정 버튼") { BottomCtas() }
    Section("하단 탭 바") { TabBar() }
}

@Composable
private fun AppBars() {
    Column(verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x2)) {
        KkugiAppBar(title = "신체 정보", onBack = {}, actions = { KkugiAppBarTextAction("건너뛰기", onClick = {}) })
        KkugiAppBar(title = "세트 기록", subtitle = "벤치프레스 · 3/5세트", onBack = {}, actions = {
            KkugiAppBarIconButton(KkugiIcons.dot3Vertical, contentDescription = "더 보기", onClick = {})
        })
        KkugiAppBar(title = "루틴 편집", onBack = {}, actions = { KkugiAppBarTextAction("완료", onClick = {}, emphasized = true) })
        Box(modifier = Modifier.fillMaxWidth().background(KkugiTheme.colors.bgNeutralSolid)) {
            KkugiAppBar(title = null, onBack = {}, transparent = true, backIcon = KkugiIcons.xmark, backContentDescription = "닫기")
        }
    }
}

@Composable
private fun ProgressAndLabels() {
    Column {
        KkugiOnboardingProgress(step = 2)
        KkugiSectionLabel(text = "활동량", hint = "평소 하루를 골라 주세요")
        KkugiSectionHeader(title = "오늘 먹은 것", linkText = "식사 기록", onLinkClick = {})
        KkugiDivider()
    }
}

@Composable
private fun Cards() {
    Column(verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x2)) {
        KkugiCard { Text("기본 카드(box-line)", color = KkugiTheme.colors.fgNeutral, style = KkugiTheme.typography.t5) }
        KkugiCard(style = KkugiCardStyle.BrandTint, onClick = {}) {
            Text("저녁 추천이 도착했어요", color = KkugiTheme.colors.fgBrand, style = KkugiTheme.typography.t3.copy(fontWeight = FontWeight.Bold))
            Text(
                "남은 640kcal에 맞는 메뉴 3개",
                color = KkugiTheme.colors.fgNeutral,
                style = KkugiTheme.typography.t5.copy(fontWeight = FontWeight.Bold),
            )
        }
        KkugiCard(
            style = KkugiCardStyle.Weak,
        ) { Text("회색 카드(box-weak)", color = KkugiTheme.colors.fgNeutral, style = KkugiTheme.typography.t5) }
    }
}

@Composable
private fun Lists() {
    var push by remember { mutableStateOf(true) }
    var picked by remember { mutableStateOf(false) }
    Column {
        KkugiListHeader(text = "알림")
        KkugiListItem(
            title = "식사 알림",
            detail = "점심 12:30",
            suffix = { KkugiSwitch(checked = push, onCheckedChange = null) },
            onClick = { push = !push },
            role = Role.Switch,
            checked = push,
        )
        KkugiListItem(
            title = "벤치프레스",
            detail = "가슴 · 바벨",
            prefix = { KkugiIcon(KkugiIcons.dumbbell, contentDescription = null, size = 22.dp) },
            suffix = { KkugiCheckboxMark(checked = picked) },
            onClick = { picked = !picked },
            role = Role.Checkbox,
            checked = picked,
        )
        KkugiListItem(title = "프로필 수정", showChevron = true, onClick = {})
        KkugiListItem(title = "버전", suffix = { Text("0.1.0", style = KkugiTheme.typography.t5, color = KkugiTheme.colors.fgNeutralSubtle) })
    }
}

@Composable
private fun FoodPhotos() {
    Row(horizontalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x3)) {
        KkugiFoodPhoto(state = KkugiFoodPhotoState.Photo) { Box(Modifier.fillMaxSize().background(KkugiTheme.colors.bgBrandWeak)) }
        KkugiFoodPhoto(state = KkugiFoodPhotoState.Empty)
        KkugiFoodPhoto(state = KkugiFoodPhotoState.Pending)
        KkugiFoodPhoto(state = KkugiFoodPhotoState.Recognized)
    }
}

@Composable
private fun Badges() {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x2),
        verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x2),
    ) {
        KkugiBadge("내가 고침")
        KkugiBadge("260kcal 남음", tone = KkugiBadgeTone.Brand)
        KkugiBadge("UP", tone = KkugiBadgeTone.Positive)
        KkugiBadge("계산 중", tone = KkugiBadgeTone.Informative)
        KkugiBadge("12:05 기준", tone = KkugiBadgeTone.Warning)
        KkugiBadge("가정값", variant = KkugiBadgeVariant.Outline)
        KkugiBadge("NEW PR", tone = KkugiBadgeTone.Warning, variant = KkugiBadgeVariant.Solid)
        KkugiBadge("최근 로그인", tone = KkugiBadgeTone.Brand, variant = KkugiBadgeVariant.Solid)
        KkugiBadge("7일 연속", size = KkugiBadgeSize.Large, tone = KkugiBadgeTone.Brand)
    }
}

@Composable
private fun Callouts() {
    Column(verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x2)) {
        KkugiCallout(text = "사진을 지우면 기록도 함께 지워져요")
        KkugiCallout(text = "꾸기가 하루 목표를 계산하고 있어요", tone = KkugiCalloutTone.Informative)
        KkugiCallout(title = "오프라인", text = "연결되면 자동으로 올려요", tone = KkugiCalloutTone.Warning)
        KkugiCallout(text = "오늘 목표를 지켰어요", tone = KkugiCalloutTone.Positive)
        KkugiPageBanner(title = "인터넷 연결이 없어요", text = "12:05 기준 정보예요")
    }
}

@Composable
private fun Progresses() {
    Column(verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x3)) {
        KkugiProgressBar(progress = 0.4f)
        KkugiStackedBar(segments = listOf(0.3f to KkugiTheme.colors.strokeBrandWeak, 0.31f to KkugiTheme.colors.bgBrandSolid))
        KkugiProgressRing(progress = 0.62f, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("남았어요", style = KkugiTheme.typography.t2, color = KkugiTheme.colors.fgNeutralSubtle)
                Text("1,232", style = KkugiTheme.typography.t9.copy(fontWeight = FontWeight.Bold), color = KkugiTheme.colors.fgNeutral)
                Text("kcal", style = KkugiTheme.typography.t2, color = KkugiTheme.colors.fgNeutralSubtle)
            }
        }
    }
}

@Composable
private fun Skeletons() {
    Column(verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x2)) {
        KkugiSkeleton(modifier = Modifier.size(width = 64.dp, height = 22.dp), shape = RoundedCornerShape(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x2)) {
            KkugiSkeleton(modifier = Modifier.size(width = 84.dp, height = 34.dp), shape = CircleShape)
            KkugiSkeleton(modifier = Modifier.size(width = 104.dp, height = 34.dp), shape = CircleShape)
        }
        KkugiSkeleton(modifier = Modifier.fillMaxWidth(0.46f).height(16.dp), shape = RoundedCornerShape(6.dp))
    }
}

@Composable
private fun Snackbars() {
    Column(verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x2)) {
        KkugiSnackbar(message = "사진을 보관했어요. 연결되면 자동으로 저장해요", actionLabel = "확인", onAction = {})
        KkugiSnackbar(message = "저장했어요", tone = KkugiSnackbarTone.Positive)
        KkugiSnackbar(message = "저장하지 못했어요", actionLabel = "다시 시도", onAction = {}, tone = KkugiSnackbarTone.Critical)
    }
}

@Composable
private fun Overlays() {
    var dialog by remember { mutableStateOf(false) }
    var leave by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x2)) {
        KkugiButton("삭제 대화상자", onClick = { dialog = true }, size = KkugiButtonSize.Small, variant = KkugiButtonVariant.NeutralWeak)
        KkugiButton("탈퇴 대화상자", onClick = { leave = true }, size = KkugiButtonSize.Small, variant = KkugiButtonVariant.NeutralWeak)
        KkugiButton("바텀시트", onClick = { sheet = true }, size = KkugiButtonSize.Small, variant = KkugiButtonVariant.NeutralWeak)
    }
    if (dialog) {
        KkugiAlertDialog(
            title = "점심 기록을 지울까요?",
            description = "지운 기록은 되돌릴 수 없어요",
            confirmText = "삭제하기",
            onConfirm = { dialog = false },
            onDismissRequest = { dialog = false },
        )
    }
    if (leave) {
        KkugiAlertDialog(
            title = "정말 탈퇴할까요?",
            description = "탈퇴하면 아래 기록이 모두 지워져요",
            confirmText = "탈퇴하기",
            dismissText = "계속 쓸게요",
            onConfirm = { leave = false },
            onDismissRequest = { leave = false },
        ) {
            KkugiDialogLossList(
                items =
                    listOf(
                        KkugiIcons.forkSpoon to "식사 기록 128개",
                        KkugiIcons.flame to "식단 스트릭 7일",
                        KkugiIcons.trophy to "뱃지 3개",
                    ),
            )
        }
    }
    if (sheet) {
        KkugiBottomSheet(
            onDismissRequest = { sheet = false },
            title = "7일 연속 뱃지를 받았어요",
            description = "일주일 동안 하루 목표를 지켰어요",
            footer = {
                KkugiButton("확인", onClick = { sheet = false }, modifier = Modifier.fillMaxWidth())
                KkugiButton(
                    "뱃지 모음 보기",
                    onClick = { sheet = false },
                    modifier = Modifier.fillMaxWidth(),
                    size = KkugiButtonSize.Medium,
                    variant = KkugiButtonVariant.Ghost,
                )
            },
        ) {
            Box(
                modifier = Modifier.size(112.dp).align(Alignment.CenterHorizontally).background(KkugiTheme.colors.bgBrandWeak, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                KkugiIcon(KkugiIcons.trophyFill, contentDescription = null, size = 48.dp, tint = KkugiTheme.colors.fgBrand)
            }
        }
    }
}

@Composable
private fun BottomCtas() {
    Column(verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x2)) {
        KkugiBottomCta { KkugiButton("다음", onClick = {}, modifier = Modifier.fillMaxWidth()) }
        KkugiBottomCta(style = KkugiBottomCtaStyle.Line) {
            KkugiButton("다시 추천", onClick = {}, modifier = Modifier.weight(1f), variant = KkugiButtonVariant.NeutralWeak)
            KkugiButton("이대로 할게요", onClick = {}, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun TabBar() {
    var tab by remember { mutableStateOf(KkugiTab.Home) }
    Box(modifier = Modifier.width(360.dp)) {
        KkugiBottomTabBar(selected = tab, onSelect = { tab = it })
    }
}
