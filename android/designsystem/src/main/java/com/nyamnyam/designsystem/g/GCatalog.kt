package com.nyamnyam.designsystem.g

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.component.KkugiTab
import kotlinx.coroutines.delay

private const val CATALOG_DELETE_MS = 1500L
private val CATALOG_WEIGHTS = listOf("80", "82.5", "85", "87.5", "90")
private val CATALOG_REPS = (1..20).map { it.toString() }

/** G components with local input, selection, and a dismissible sheet. No repositories or API calls. */
@Composable
fun GCatalog(
    modifier: Modifier = Modifier,
    scrollable: Boolean = true,
) {
    var nickname by rememberSaveable { mutableStateOf("튼튼이") }
    var search by rememberSaveable { mutableStateOf("김치") }
    var selected by rememberSaveable { mutableStateOf(true) }
    var portion by rememberSaveable { mutableStateOf(2) }
    var sheet by rememberSaveable { mutableStateOf(false) }
    var deleteSheet by rememberSaveable { mutableStateOf(false) }
    var tab by remember { mutableStateOf(KkugiTab.Meal) }
    var badgeSheet by rememberSaveable { mutableStateOf(false) }
    var weightIndex by rememberSaveable { mutableStateOf(1) }
    var repsIndex by rememberSaveable { mutableStateOf(1) }
    var step by rememberSaveable { mutableStateOf(2.5f) }
    var finishDialog by rememberSaveable { mutableStateOf(false) }
    var finishSheet by rememberSaveable { mutableStateOf(false) }
    val toast = rememberGToastState()
    val scroll = if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier
    Column(
        modifier.then(scroll).padding(GTheme.spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
    ) {
        GAppBar("시안 G · 공통 부품", onBack = {}, action = { GText("1 / 3", style = GTheme.typography.lbl, color = GTheme.colors.muted) })
        GAppBar("", onBack = {}, navigationIcon = "x", action = {
            GChip("저녁 · 오후 6:42", selected = false, onClick = {}, trailingIcon = "down")
        })
        GProgressBar(1f / 3f)
        GProgressBar(0.62f, height = 6.dp)
        GHero(Modifier.fillMaxWidth()) {
            Column {
                GCharacter("wave", Modifier.size(GTheme.spacing.characterHero))
                GText("꾸준히 기록하는 뻐꾸기", style = GTheme.typography.lbl, color = GTheme.colors.muted)
            }
        }
        GText("찍기만 하면 꾸기가 기록해 둘게요", style = GTheme.typography.heading)
        Row(verticalAlignment = Alignment.Bottom) {
            GText(
                "1,240",
                style =
                    GTheme.typography.body
                        .copy(fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                        .gNum(),
            )
            GText(" / 1,850kcal", color = GTheme.colors.muted)
        }
        GSectionHeading("버튼")
        GButtonTone.entries.forEach { tone ->
            GButton(tone.name, onClick = { sheet = true }, modifier = Modifier.fillMaxWidth(), tone = tone)
        }
        GButton("준비 중", {}, enabled = false, modifier = Modifier.fillMaxWidth())
        GButton("결과 더 보기", {}, Modifier.fillMaxWidth(), tone = GButtonTone.Neutral, size = GButtonSize.Small)
        GSectionHeading("카드와 목록")
        GCard(Modifier.fillMaxWidth()) {
            GText("오늘 남은 칼로리", color = GTheme.colors.muted)
            GText("610 kcal", style = GTheme.typography.number)
            GProgressBar(1240f / 1850f)
        }
        GListCard(Modifier.fillMaxWidth()) {
            item(onClick = { sheet = true }) {
                Column(Modifier.weight(1f)) {
                    GText("김치찌개", style = GTheme.typography.option.copy(fontWeight = FontWeight.Bold))
                    GText("1인분 · 400g", style = GTheme.typography.small, color = GTheme.colors.muted)
                }
                GText("310kcal", style = GTheme.typography.body.copy(fontWeight = FontWeight.Bold))
                GIcon("chev", null, tint = GTheme.colors.muted, size = 13.dp)
            }
            link("다른 음식 찾기", onClick = { sheet = true }, icon = "plus")
            item {
                GText("합계", Modifier.weight(1f))
                GText(
                    "610kcal",
                    style =
                        GTheme.typography.body
                            .copy(fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            .gNum(),
                )
            }
        }
        GSelectionCard("체중 줄이기", "하루 목표를 조금 낮게 잡아요", selected, { selected = true })
        GSelectionCard("지금 체중 유지하기", "먹은 만큼 움직이게 도와요", !selected, { selected = false })
        GSectionHeading("칩과 표시")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.tiny),
            verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
        ) {
            listOf("½인분", "1인분", "1½인분", "2인분").forEachIndexed { index, label ->
                GChip(label, portion == index, { portion = index })
            }
            GChip("저녁", selected = false, onClick = {}, tone = GChipTone.Blue, trailingIcon = "down")
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
            GKeyword("610 남음")
            GStat("12일") { GFlame(size = 14.dp, color = GTheme.colors.primary) }
        }
        GBanner("워치에서 운동 중이에요. 폰은 보기만 해요", icon = "bolt")
        GSectionHeading("화면 상태")
        GLoadingState()
        GLoadingState(message = null)
        GErrorState(onRetry = { sheet = true }, onHome = { sheet = true })
        // 높이가 정해진 자리: E2처럼 버튼이 아래 `.foot`에 붙고 본문은 아래 120을 뺀 영역의 가운데에 놓인다
        Box(Modifier.fillMaxWidth().height(520.dp)) {
            GErrorState(
                onRetry = { sheet = true },
                title = "사진을 불러오지 못했어요",
                message = "기록은 그대로 있어요.\n잠시 뒤에 다시 시도해 주세요.",
                retryLabel = "다시 불러오기",
                secondaryLabel = "직접 입력하기",
                onSecondary = { sheet = true },
            )
        }
        GEmptyState("아직 기록이 없어요", message = "첫 기록을 남겨 주세요")
        GOfflineBanner()
        GSectionHeading("입력")
        GTextField(nickname, { nickname = it }, "닉네임", placeholder = "이름을 입력해 주세요", supportingText = "2자 이상 12자 이하로 적어 주세요")
        GTextField(
            search,
            { search = it },
            "음식 검색",
            labelVisible = false,
            placeholder = "음식 이름",
            leadingIcon = "search",
            onClear = { search = "" },
        )
        GSectionHeading("꾸기 · 안내 · 진행")
        GSpeechBubble("점심 든든했겠다! 저녁은 가볍게 가자")
        GSpeechBubble("지하철이었나 봐요! 연결되면 제가 마저 할게요", pose = "f-calm", white = true)
        GCallout("이 카탈로그는 예시 데이터를 사용해요")
        GStreakDays(listOf(true, null, false, false, false, false, false))
        GProgressRing(0.67f, Modifier.size(GTheme.spacing.characterSmall))
        GButton("시트 열기", { sheet = true }, modifier = Modifier.fillMaxWidth())
        GButton("삭제 시트 열기", { deleteSheet = true }, Modifier.fillMaxWidth(), tone = GButtonTone.Neutral)
        GButton("뱃지 획득 시트 열기", { badgeSheet = true }, modifier = Modifier.fillMaxWidth())
        GSectionHeading("운동 부품")
        GNumberedHeading("01", "오늘", trailing = "오후 7:00 예정")
        Row(verticalAlignment = Alignment.CenterVertically) {
            GText("이번 주 운동 2 / 3회", Modifier.weight(1f))
            GHalfGauge(2f / 3f) {
                GCharacter("f-smile", Modifier.align(Alignment.BottomCenter).size(46.dp), contentDescription = null)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small), verticalAlignment = Alignment.CenterVertically) {
            GProgressCells(4, 1)
            GText("1 / 4", style = GTheme.typography.small, color = GTheme.colors.muted)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            val weights = CATALOG_WEIGHTS
            GWheelPicker(
                weights,
                weightIndex,
                { weightIndex = it },
                "무게",
                Modifier.width(72.dp),
                unit = "kg",
                onDirectInput = { text -> weights.indexOf(text).takeIf { it >= 0 }?.let { weightIndex = it } },
            )
            GText("kg", style = GTheme.typography.small, color = GTheme.colors.muted)
            GText("×", Modifier.padding(horizontal = 4.dp), color = GTheme.colors.muted)
            GWheelPicker(
                values = CATALOG_REPS,
                selectedIndex = repsIndex,
                onSelectedIndexChange = { repsIndex = it },
                contentDescription = "횟수",
                modifier = Modifier.width(40.dp),
                unit = "회",
                keyboardType = KeyboardType.Number,
            )
            GText("회", style = GTheme.typography.small, color = GTheme.colors.muted)
        }
        GSegmented(
            options = listOf(1.25f, 2.5f, 5f, 10f),
            selected = step,
            onSelect = { step = it },
            modifier = Modifier.align(Alignment.End),
            label = { "${it.toString().removeSuffix(".0")}kg" },
        )
        GSwipeRow(onDelete = { toast.show("5세트를 지웠어요") }, Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().height(36.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                GText("5세트 · 82.5kg × 8회 · 왼쪽으로 밀기")
            }
        }
        GWeekMarks(
            listOf(
                GWeekMark("9/29", GWeekMarkState.Empty),
                GWeekMark("10/6", GWeekMarkState.Done),
                GWeekMark("10/13", GWeekMarkState.Done),
                GWeekMark("10/20", GWeekMarkState.Done),
                GWeekMark("10/27", GWeekMarkState.Current),
            ),
        )
        GButton("토스트 띄우기", { toast.show("벤치프레스 5세트를 마쳤어요") }, Modifier.fillMaxWidth(), tone = GButtonTone.Neutral)
        GButton("확인 창 열기", { finishDialog = true }, Modifier.fillMaxWidth(), tone = GButtonTone.Line)
        GButton("확인 시트 열기", { finishSheet = true }, Modifier.fillMaxWidth(), tone = GButtonTone.Line)
        GToastHost(toast)
        GSectionHeading("하단 고정 영역과 탭 바")
        Box(Modifier.fillMaxWidth()) {
            GFootBar {
                GButton("다시 찍기", {}, tone = GButtonTone.Neutral)
                GButton("적용", {}, Modifier.flex(2f))
            }
        }
        GFootBar(vertical = true) {
            GButton("카카오로 시작하기", {}, containerColor = GTheme.colors.kakao, contentColor = GTheme.colors.kakaoInk)
            GButton("Google로 시작하기", {}, tone = GButtonTone.Outline)
        }
        Spacer(Modifier.height(GTheme.spacing.large))
        GBottomBar(selected = tab, onSelect = { tab = it }, onCapture = { sheet = true })
        GSectionHeading("시안 G 아이콘 ${GAssets.icons.size}개")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
            verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
        ) {
            GAssets.icons.keys.forEach { GIcon(it, it) }
        }
        GSectionHeading("꾸기 포즈 ${GAssets.characters.size}개")
        FlowRow {
            GAssets.characters.keys.forEach { GCharacter(it, Modifier.size(GTheme.spacing.characterSmall)) }
        }
    }
    if (badgeSheet) {
        GBadgeEarnedSheet(
            title = "첫 식사 뱃지를 받았어요",
            description = "첫 식사를 기록했어요.",
            earnedOn = "11월 10일",
            onDismiss = { badgeSheet = false },
            secondaryLabel = "뱃지 모음 보기",
            onSecondaryClick = { badgeSheet = false },
        )
    }
    if (finishDialog) {
        GConfirmDialog(
            title = "점심 기록을 지울까요?",
            message = "제육볶음, 공깃밥, 된장국 920kcal가 오늘 기록에서 빠져요. 지우면 되돌릴 수 없어요.",
            confirmLabel = "지우기",
            onConfirm = { finishDialog = false },
            dismissLabel = "취소",
            onDismiss = { finishDialog = false },
        )
    }
    if (finishSheet) {
        GConfirmSheet(
            title = "운동을 끝낼까요?",
            message = "끝낸 2세트까지만 기록해요. 벤치프레스의 남은 3세트와 다른 종목 4개는 기록하지 않아요.",
            confirmLabel = "끝내기",
            onConfirm = { finishSheet = false },
            dismissLabel = "계속하기",
            onDismiss = { finishSheet = false },
        )
    }
    if (sheet) {
        GSheet({ sheet = false }, "시트 예시") {
            GSpeechBubble("덮개를 누르거나 아래로 끌어 닫을 수 있어요")
            // dismiss()는 덮개로 닫을 때와 같은 0.35초 전환을 마친 뒤 onDismiss를 부른다
            GButton("적용", { dismiss() }, Modifier.fillMaxWidth())
        }
    }
    if (deleteSheet) {
        var deleting by remember { mutableStateOf(false) }
        GSheet({ deleteSheet = false }, "이 기록을 지울까요?", dismissible = !deleting) {
            if (deleting) {
                LaunchedEffect(Unit) {
                    delay(CATALOG_DELETE_MS)
                    dismiss()
                }
            }
            GText(if (deleting) "지우는 중이에요. 끝날 때까지 닫히지 않아요" else "지운 기록은 되돌릴 수 없어요", color = GTheme.colors.muted)
            GButton(
                text = if (deleting) "지우는 중" else "삭제",
                onClick = { deleting = true },
                modifier = Modifier.fillMaxWidth(),
                enabled = !deleting,
                tone = GButtonTone.Danger,
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun GCatalogPreview() {
    GTheme { GCatalog() }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 780, fontScale = 1.3f)
@Composable
private fun GCatalogLargeFontPreview() {
    GTheme { GCatalog() }
}
