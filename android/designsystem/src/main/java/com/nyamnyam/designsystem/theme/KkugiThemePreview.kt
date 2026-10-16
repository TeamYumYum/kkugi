package com.nyamnyam.designsystem.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

@Preview(name = "색", showBackground = true, widthDp = 360)
@Composable
private fun ColorsPreview() {
    KkugiTheme {
        val c = KkugiTheme.colors
        Column(
            modifier = Modifier.padding(KkugiTheme.spacing.globalGutter),
            verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x2),
        ) {
            Swatch("fg-neutral", c.fgNeutral)
            Swatch("fg-neutral-muted", c.fgNeutralMuted)
            Swatch("fg-neutral-subtle", c.fgNeutralSubtle)
            Swatch("fg-brand", c.fgBrand)
            Swatch("bg-brand-solid", c.bgBrandSolid)
            Swatch("bg-brand-solid 버튼", c.bgBrandSolidButton)
            Swatch("bg-brand-weak", c.bgBrandWeak)
            Swatch("bg-neutral-weak", c.bgNeutralWeak)
            Swatch("bg-positive-solid", c.bgPositiveSolid)
            Swatch("bg-informative-solid", c.bgInformativeSolid)
            Swatch("bg-warning-solid", c.bgWarningSolid)
            Swatch("bg-critical-solid", c.bgCriticalSolid)
            Swatch("stroke-neutral-weak", c.strokeNeutralWeak)
        }
    }
}

@Composable
private fun Swatch(
    name: String,
    color: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x3),
    ) {
        Box(
            modifier =
                Modifier
                    .size(KkugiTheme.spacing.x8)
                    .background(color, RoundedCornerShape(KkugiTheme.radius.r2))
                    .border(1.dp, KkugiTheme.colors.strokeNeutralMuted, RoundedCornerShape(KkugiTheme.radius.r2)),
        )
        Text(text = name, style = KkugiTheme.typography.t4, color = KkugiTheme.colors.fgNeutral)
    }
}

@Preview(name = "글자", showBackground = true, widthDp = 360)
@Composable
private fun TypographyPreview() {
    KkugiTheme {
        val t = KkugiTheme.typography
        Column(
            modifier = Modifier.padding(KkugiTheme.spacing.globalGutter),
            verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x1),
        ) {
            Sample("t10 로그인 첫 화면", t.t10.copy(fontWeight = FontWeight.Bold))
            Sample("t9 화면 제목", t.t9.copy(fontWeight = FontWeight.Bold))
            Sample("t8 앱바 큰 제목", t.t8)
            Sample("t7 섹션 숫자 1,240", t.t7.tabularNumbers())
            Sample("t6 카드 제목", t.t6)
            Sample("t5 본문, 버튼", t.t5)
            Sample("t4 라벨, 칩", t.t4)
            Sample("t3 캡션, 단위 kcal", t.t3)
            Sample("t2 약관", t.t2)
            Sample("t1 하단 탭", t.t1)
        }
    }
}

@Composable
private fun Sample(
    text: String,
    style: TextStyle,
) {
    Text(text = text, style = style, color = KkugiTheme.colors.fgNeutral)
}

@Preview(name = "Material 버튼", showBackground = true)
@Composable
private fun MaterialButtonPreview() {
    KkugiTheme {
        Button(onClick = {}, modifier = Modifier.padding(KkugiTheme.spacing.x4)) {
            Text(text = "저장하기")
        }
    }
}
