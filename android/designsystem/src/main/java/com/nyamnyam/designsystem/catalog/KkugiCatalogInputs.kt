package com.nyamnyam.designsystem.catalog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import com.nyamnyam.designsystem.component.KkugiCheckbox
import com.nyamnyam.designsystem.component.KkugiChip
import com.nyamnyam.designsystem.component.KkugiChipSize
import com.nyamnyam.designsystem.component.KkugiChipTabs
import com.nyamnyam.designsystem.component.KkugiChipVariant
import com.nyamnyam.designsystem.component.KkugiQuantityPicker
import com.nyamnyam.designsystem.component.KkugiQuantityPickerSize
import com.nyamnyam.designsystem.component.KkugiRadio
import com.nyamnyam.designsystem.component.KkugiSegmentedButton
import com.nyamnyam.designsystem.component.KkugiSelectBox
import com.nyamnyam.designsystem.component.KkugiSelectCard
import com.nyamnyam.designsystem.component.KkugiSwitch
import com.nyamnyam.designsystem.component.KkugiTextField
import com.nyamnyam.designsystem.component.KkugiTextFieldSize
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme

/** 카탈로그의 입력·선택 부품 절. 상태를 가진 예시라 눌러서 동작을 확인할 수 있다. */
@Composable
internal fun InputSections() {
    Section("입력창") { TextFields() }
    Section("수량 선택") { QuantityPickers() }
    Section("칩") { Chips() }
    Section("칩 탭") { ChipTabsSample() }
    Section("분할 버튼") { SegmentedSample() }
    Section("선택 상자") { SelectBoxes() }
    Section("선택 카드") { SelectCards() }
    Section("체크, 라디오, 스위치") { Marks() }
}

@Composable
private fun TextFields() {
    var nickname by remember { mutableStateOf("") }
    var height by remember { mutableStateOf("170") }
    var search by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x4)) {
        KkugiTextField(
            value = nickname,
            onValueChange = { nickname = it },
            label = "닉네임",
            placeholder = "2~12자로 입력해 주세요",
            description = "다른 사람에게 보이는 이름이에요",
            errorMessage = if (nickname.length == 1) "2자 이상 입력해 주세요" else null,
        )
        KkugiTextField(
            value = height,
            onValueChange = { height = it },
            label = "키",
            optional = true,
            unit = "cm",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        KkugiTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = "음식 이름 검색",
            size = KkugiTextFieldSize.Medium,
            prefixIcon = KkugiIcons.magnifyingglass,
        )
        KkugiTextField(value = "수정할 수 없어요", onValueChange = {}, label = "비활성", enabled = false)
    }
}

@Composable
private fun QuantityPickers() {
    var weight by remember { mutableIntStateOf(60) }
    var reps by remember { mutableIntStateOf(10) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KkugiQuantityPicker(
            value = "$weight",
            onDecrease = { weight-- },
            onIncrease = { weight++ },
            modifier = Modifier.weight(1f),
            size = KkugiQuantityPickerSize.Large,
        )
        KkugiQuantityPicker(
            value = "$reps",
            onDecrease = { reps-- },
            onIncrease = { reps++ },
            decreaseEnabled = reps > 1,
        )
    }
}

@Composable
private fun Chips() {
    val options = listOf("견과류", "우유", "갑각류", "밀가루", "없어요")
    var picked by remember { mutableStateOf(setOf("우유")) }
    Column(verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x3)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.betweenChips),
            verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.betweenChips),
        ) {
            options.forEach { option ->
                KkugiChip(
                    text = option,
                    selected = option in picked,
                    onClick = { picked = if (option in picked) picked - option else picked + option },
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.betweenChips)) {
            KkugiChip("작은 칩", selected = false, onClick = {}, size = KkugiChipSize.Small)
            KkugiChip(
                "추천 질문",
                selected = false,
                onClick = {},
                size = KkugiChipSize.Small,
                variant = KkugiChipVariant.OutlineWeak,
                role = Role.Button,
            )
            KkugiChip(
                "직접 찾기",
                selected = false,
                onClick = {},
                variant = KkugiChipVariant.OutlineWeak,
                prefixIcon = KkugiIcons.magnifyingglass,
                role = Role.Button,
            )
            KkugiChip("비활성", selected = true, onClick = {}, enabled = false)
        }
    }
}

@Composable
private fun ChipTabsSample() {
    var index by remember { mutableIntStateOf(0) }
    KkugiChipTabs(tabs = listOf("전체", "가슴", "등", "하체", "어깨", "팔", "유산소"), selectedIndex = index, onSelect = { index = it })
}

@Composable
private fun SegmentedSample() {
    var gender by remember { mutableIntStateOf(0) }
    var times by remember { mutableIntStateOf(1) }
    var unanswered by remember { mutableStateOf<Int?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x3)) {
        KkugiSegmentedButton(options = listOf("남성", "여성"), selectedIndex = gender, onSelect = { gender = it })
        KkugiSegmentedButton(options = listOf("1~2회", "3~4회", "5회 이상"), selectedIndex = times, onSelect = { times = it })
        // 선택 없음. 누르면 표시기가 그 칸에 바로 나타난다
        KkugiSegmentedButton(options = listOf("남성", "여성"), selectedIndex = unanswered, onSelect = { unanswered = it })
    }
}

@Composable
private fun SelectBoxes() {
    val goals =
        listOf(
            Triple("체중 감량", "먹은 만큼 덜 먹고 움직여요", KkugiIcons.flameFill),
            Triple("근육 늘리기", "단백질과 운동을 챙겨요", KkugiIcons.dumbbell),
            Triple("건강 유지", "지금 몸을 꾸준히 지켜요", KkugiIcons.leaf),
        )
    var picked by remember { mutableIntStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x2 + KkugiTheme.spacing.x1 / 2)) {
        goals.forEachIndexed { i, (title, desc, icon) ->
            KkugiSelectBox(title = title, description = desc, icon = icon, selected = picked == i, onClick = { picked = i })
        }
    }
}

@Composable
private fun SelectCards() {
    val places = listOf("헬스장" to KkugiIcons.dumbbell, "홈트" to KkugiIcons.house, "러닝" to KkugiIcons.figureRun)
    var picked by remember { mutableStateOf(setOf("헬스장")) }
    Row(horizontalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x2)) {
        places.forEach { (name, icon) ->
            KkugiSelectCard(
                text = name,
                icon = icon,
                selected = name in picked,
                onClick = { picked = if (name in picked) picked - name else picked + name },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun Marks() {
    var checked by remember { mutableStateOf(true) }
    var radio by remember { mutableIntStateOf(0) }
    var on by remember { mutableStateOf(true) }
    Column(verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x2)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            KkugiCheckbox(checked = checked, onCheckedChange = { checked = it })
            Text("체크", color = KkugiTheme.colors.fgNeutral, style = KkugiTheme.typography.t4)
            KkugiCheckbox(checked = true, onCheckedChange = {}, enabled = false)
            KkugiCheckbox(checked = false, onCheckedChange = {}, enabled = false)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            repeat(3) { i -> KkugiRadio(selected = radio == i, onClick = { radio = i }) }
            KkugiRadio(selected = true, onClick = {}, enabled = false)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            KkugiSwitch(checked = on, onCheckedChange = { on = it })
            KkugiSwitch(checked = !on, onCheckedChange = { on = !it })
            KkugiSwitch(checked = true, onCheckedChange = {}, enabled = false)
        }
    }
}
