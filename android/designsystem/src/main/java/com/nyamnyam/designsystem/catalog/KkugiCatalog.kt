package com.nyamnyam.designsystem.catalog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonSize
import com.nyamnyam.designsystem.component.KkugiButtonVariant
import com.nyamnyam.designsystem.component.KkugiIconButton
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme

/**
 * 공통 부품을 한 화면에 모아 보는 카탈로그. 개발 중 확인용이며, 디버그 빌드에서 홈 로고를 길게 눌러 여는 개발 메뉴에서 연다.
 * 새 부품을 만들면 여기에 절을 하나 추가한다.
 */
@Composable
fun KkugiCatalog(modifier: Modifier = Modifier) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(KkugiTheme.spacing.globalGutter),
        verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x6),
    ) {
        Section("버튼 크기") { ButtonSizes() }
        Section("버튼 변형") { ButtonVariants() }
        Section("아이콘 버튼") { IconButtons() }
        InputSections()
        DisplaySections()
        Section("아이콘 ${ALL_ICONS.size}개") { IconGrid() }
        Section("시안 G · 독립 테마") {
            com.nyamnyam.designsystem.g.GTheme {
                com.nyamnyam.designsystem.g
                    .GCatalog(scrollable = false)
            }
        }
    }
}

@Composable
internal fun Section(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x3)) {
        Text(
            text = title,
            style = KkugiTheme.typography.t6.copy(fontWeight = FontWeight.Bold),
            color = KkugiTheme.colors.fgNeutral,
        )
        content()
    }
}

@Composable
private fun ButtonSizes() {
    Column(verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x2)) {
        KkugiButton("다음", onClick = {}, modifier = Modifier.fillMaxWidth())
        FlowRow(horizontalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x2)) {
            KkugiButton("시작", onClick = {}, size = KkugiButtonSize.Medium)
            KkugiButton("기록하기", onClick = {}, size = KkugiButtonSize.Small)
            KkugiButton("더 보기", onClick = {}, size = KkugiButtonSize.XSmall, variant = KkugiButtonVariant.NeutralWeak)
        }
        KkugiButton(
            "사진 찍기",
            onClick = {},
            size = KkugiButtonSize.Medium,
            prefixIcon = KkugiIcons.cameraFill,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x2)) {
            KkugiButton("저장 중", onClick = {}, size = KkugiButtonSize.Medium, loading = true)
            KkugiButton("비활성", onClick = {}, size = KkugiButtonSize.Medium, enabled = false)
        }
    }
}

@Composable
private fun ButtonVariants() {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x2),
        verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x2),
    ) {
        KkugiButtonVariant.entries.forEach { variant ->
            KkugiButton(variant.name, onClick = {}, size = KkugiButtonSize.Medium, variant = variant)
        }
    }
}

@Composable
private fun IconButtons() {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x2)) {
        KkugiIconButton(KkugiIcons.chevronLeft, contentDescription = "뒤로", onClick = {})
        KkugiIconButton(KkugiIcons.bell, contentDescription = "알림", onClick = {})
        KkugiIconButton(
            KkugiIcons.plus,
            contentDescription = "추가",
            onClick = {},
            variant = KkugiButtonVariant.BrandSolid,
            size = KkugiButtonSize.Large,
        )
    }
}

@Composable
private fun IconGrid() {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x3),
        verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x3),
    ) {
        ALL_ICONS.forEach { icon ->
            KkugiIcon(icon, contentDescription = null, tint = KkugiTheme.colors.fgNeutral)
        }
    }
}

private val ALL_ICONS: List<Int> get() = KkugiIcons.all

@Preview(showBackground = true, widthDp = 360, heightDp = 1400)
@Composable
private fun KkugiCatalogPreview() {
    KkugiTheme { KkugiCatalog() }
}
