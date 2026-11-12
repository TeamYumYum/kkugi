package com.nyamnyam.feature.workout.ui.routinerecommend

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GCssShadow
import com.nyamnyam.designsystem.g.GFootBar
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.gCssShadow
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.BodyPart
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * 규칙 추천(W43)과 AI 추천 결과(W52)가 함께 쓰는 조각. 크기는 시안 px 숫자 그대로다(GTheme이 배율을 곱한다).
 * 루틴 카드(`rcard`), 종목 칩(`xchip`), 바꾸기·빼기 시트(`exSheet`), 저장 뒤 화면(`savedScr`), 실패 화면(`failScr`).
 */

/** `.t4` 11.5px 400 #868E96 */
@Composable
internal fun t4Style(): TextStyle = GTheme.typography.body.copy(fontSize = 11.5.sp)

/** `.t3` 13px 500 #495057. 화면마다 크기와 굵기를 바꿔 쓴다 */
@Composable
internal fun t3Style(): TextStyle = GTheme.typography.body.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium)

/** `.h` 19px 800. 실패·기다림 화면의 제목 */
@Composable
internal fun failTitleStyle(): TextStyle = GTheme.typography.heading.copy(fontSize = 19.sp)

/** `.v3 .card`: 흰 바탕, 모서리 18, 그림자 `0 1px 3px rgba(31,35,40,.05)` */
@Composable
internal fun Modifier.recCard(
    color: Color = GTheme.colors.surface,
    shadow: Boolean = true,
): Modifier {
    val shape = RoundedCornerShape(CARD_RADIUS.dp)
    val shadowColor = GTheme.colors.cardShadow
    return this
        .then(if (shadow) Modifier.gCssShadow(shape, GCssShadow(y = 1.dp, blur = 3.dp, color = shadowColor)) else Modifier)
        .clip(shape)
        .background(color)
}

/**
 * `.fchip`: 알약, 안쪽 1 #DDE3EA 테두리, 13px 500 #495057. 고르면(`.on`) 회색 바탕·테두리 없음·#1F2328 600이다.
 * 설문 칩(`chs`)은 [height] 30·좌우 11·12.5px이고, 고르면 12 크기 체크를 앞에 붙인다([check]).
 * 막힌 칩은 #C5CCD3 글자에 줄을 긋고 테두리를 #EEF0F3으로 바꾼다.
 */
@Composable
internal fun FChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 34.dp,
    horizontalPadding: Dp = 14.dp,
    fontSize: Float = 13f,
    check: Boolean = false,
    role: Role = Role.Checkbox,
) {
    val colors = GTheme.colors
    val ring = if (enabled) FCHIP_RING else REMOVED_CHIP
    Row(
        modifier
            .height(height)
            .clip(CircleShape)
            .background(if (selected) colors.neutral else colors.transparent)
            .then(if (selected) Modifier else Modifier.border(1.dp, ring, CircleShape))
            .selectable(selected = selected, enabled = enabled, role = role, onClick = onClick)
            .padding(horizontal = horizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected && check) GIcon("check", null, tint = colors.text, size = 12.dp)
        GText(
            text,
            style =
                GTheme.typography.body.copy(
                    fontSize = fontSize.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    textDecoration = if (enabled) null else TextDecoration.LineThrough,
                ),
            color =
                when {
                    !enabled -> REMOVED_TEXT
                    selected -> colors.text
                    else -> colors.subtleText
                },
            maxLines = 1,
        )
    }
}

/** "저장할 루틴" 줄. 오른쪽에 종목을 누르면 바꾸거나 뺀다는 안내를 둔다 */
@Composable
internal fun RoutineSectionHeader(modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(18.dp), verticalAlignment = Alignment.CenterVertically) {
        GText(
            stringResource(R.string.w_rec_section),
            Modifier.weight(1f),
            style = t3Style().copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
            color = GTheme.colors.subtleText,
        )
        GText(stringResource(R.string.w_rec_section_hint), style = t4Style(), color = GTheme.colors.muted)
    }
}

/**
 * `rcard`: 체크, 루틴 이름(14px 700), 종목 수, 그 아래 종목 칩. 종목 이름만 보이고 세트·횟수·무게는 보이지 않는다(REQ-WORKOUT-32).
 * 체크 줄 전체가 checkbox다. 종목을 모두 뺀 루틴은 고를 수 없다.
 */
@Composable
internal fun RecommendRoutineCard(
    routine: RoutineChoiceUi,
    enabled: Boolean,
    onToggle: () -> Unit,
    onExerciseClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GTheme.colors
    Column(
        modifier
            .fillMaxWidth()
            .recCard()
            .padding(start = 12.dp, end = 12.dp, top = 9.dp, bottom = 11.dp),
    ) {
        val selectLabel = stringResource(R.string.routine_recommend_select, routine.name)
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 26.dp)
                .toggleable(
                    value = routine.isSelected,
                    enabled = enabled && routine.canSelect,
                    role = Role.Checkbox,
                    onValueChange = { onToggle() },
                ).semantics { contentDescription = selectLabel },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CheckMark(routine.isSelected, routine.canSelect)
            GText(
                routine.name,
                style = GTheme.typography.body.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                color = if (routine.canSelect) colors.text else colors.muted,
            )
            GText(stringResource(R.string.w_rec_exercise_count, routine.remaining.size), style = t4Style(), color = colors.muted)
            if (routine.nameTaken) {
                GText(stringResource(R.string.w_rec_name_taken), style = t4Style(), color = colors.trophyInk)
            }
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(top = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            routine.exercises.forEachIndexed { index, exercise ->
                ExerciseChip(exercise, enabled) { onExerciseClick(index) }
            }
        }
    }
}

/** `cbx`: 22, 모서리 7. 고르면 잉크 바탕에 흰 체크 13, 아니면 흰 바탕에 안쪽 1.5 #CED4DA 테두리 */
@Composable
private fun CheckMark(
    checked: Boolean,
    enabled: Boolean,
) {
    val colors = GTheme.colors
    val shape = RoundedCornerShape(7.dp)
    Box(
        Modifier
            .size(22.dp)
            .clip(shape)
            .background(
                if (checked) {
                    colors.ink
                } else if (enabled) {
                    colors.surface
                } else {
                    colors.neutral
                },
            ).then(
                if (checked) {
                    Modifier
                } else {
                    Modifier.drawBehind {
                        val stroke = 1.5.dp.toPx()
                        drawRoundRect(
                            colors.controlBorder,
                            topLeft = Offset(stroke / 2, stroke / 2),
                            size = Size(size.width - stroke, size.height - stroke),
                            cornerRadius =
                                androidx.compose.ui.geometry
                                    .CornerRadius(7.dp.toPx() - stroke / 2),
                            style =
                                androidx.compose.ui.graphics.drawscope
                                    .Stroke(stroke),
                        )
                    }
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) GIcon("check", null, tint = colors.surface, size = 13.dp)
    }
}

/**
 * `xchip`: 높이 26, 좌우 9, 11.5px 500, 회색 알약. 유산소 자리는 이름 뒤에 작은 "유산소"(9.5px 700 #2E6DB4)를 붙인다.
 * 누르면 바꾸기·빼기 시트를 연다. 뺀 종목은 흐리게 줄을 긋고, 누르면 되돌린다.
 */
@Composable
private fun ExerciseChip(
    exercise: ExerciseChoiceUi,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = GTheme.colors
    val removed = exercise.removed
    val description = if (removed) stringResource(R.string.w_rec_chip_removed, exercise.nameKo) else exercise.nameKo
    val clickLabel = stringResource(if (removed) R.string.w_rec_chip_restore else R.string.w_rec_chip_action)
    Row(
        Modifier
            .height(26.dp)
            .clip(CircleShape)
            .background(if (removed) REMOVED_CHIP else colors.neutral)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = clickLabel, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GText(
            exercise.nameKo,
            style =
                GTheme.typography.body.copy(
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    textDecoration = if (removed) TextDecoration.LineThrough else null,
                ),
            color = if (removed) REMOVED_TEXT else colors.text,
            maxLines = 1,
        )
        if (exercise.isCardioSlot && !removed) {
            Spacer(Modifier.width(5.dp))
            GText(
                bodyPartLabel(BodyPart.CARDIO),
                style = GTheme.typography.body.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                color = colors.primaryInk,
            )
        }
    }
}

/**
 * W44 `exSheet`: 루틴 이름과 몇 번째 종목인지, 종목 이름(19px 700), 두 동작(바꾸기·빼기)을 담은 회색 카드, 아래 안내와 "닫기".
 * 빼기는 결과(종목 수)를 함께 적고 확인 창 없이 바로 뺀다.
 */
@Composable
internal fun ExerciseActionSheet(
    routine: RoutineChoiceUi,
    exerciseIndex: Int,
    onSwap: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    val exercise = routine.exercises.getOrNull(exerciseIndex) ?: return
    val colors = GTheme.colors
    GSheet(onDismiss = onDismiss) {
        Column {
            GText(
                stringResource(R.string.w_rec_sheet_position, routine.name, exerciseIndex + 1),
                style = t4Style(),
                color = colors.muted,
            )
            GText(
                exercise.nameKo,
                style = GTheme.typography.body.copy(fontSize = 19.sp, fontWeight = FontWeight.Bold, lineHeight = 1.3.em),
            )
        }
        Column(
            Modifier
                .fillMaxWidth()
                .recCard(color = SHEET_CARD, shadow = false)
                .padding(horizontal = 14.dp),
        ) {
            SheetAction(
                icon = SwapIcon,
                iconTint = colors.text,
                title = stringResource(R.string.w_rec_sheet_swap),
                titleColor = colors.text,
                hint =
                    if (exercise.isCardioSlot) {
                        stringResource(R.string.w_rec_sheet_swap_hint_cardio)
                    } else {
                        stringResource(R.string.w_rec_sheet_swap_hint, bodyPartLabel(exercise.original.bodyPart))
                    },
                divided = false,
                chevron = true,
                onClick = onSwap,
            )
            val left = routine.remaining.size - 1
            SheetAction(
                icon = MinusCircleIcon,
                iconTint = DANGER_INK,
                title = stringResource(R.string.w_rec_sheet_remove),
                titleColor = DANGER_INK,
                hint =
                    if (left > 0) {
                        stringResource(R.string.w_rec_sheet_remove_hint, routine.name, topicParticle(routine.name), left)
                    } else {
                        stringResource(R.string.w_rec_sheet_remove_last, routine.name, topicParticle(routine.name))
                    },
                divided = true,
                chevron = false,
                onClick = onRemove,
            )
        }
        GText(
            stringResource(R.string.w_rec_sheet_note),
            Modifier.fillMaxWidth(),
            style = t4Style(),
            color = colors.muted,
            textAlign = TextAlign.Center,
        )
        GButton(stringResource(R.string.w_rec_sheet_close), { dismiss() }, Modifier.fillMaxWidth(), tone = GButtonTone.Neutral)
    }
}

/** `.it`: 위 11·아래 11, 최소 44, 간격 10. 30 크기 흰 원 안의 15 아이콘, 13.5px 700 제목과 `.t4` 설명 */
@Composable
private fun SheetAction(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    titleColor: Color,
    hint: String,
    divided: Boolean,
    chevron: Boolean,
    onClick: () -> Unit,
) {
    val colors = GTheme.colors
    val line = colors.line
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .then(
                if (divided) Modifier.drawBehind { drawRect(line, Offset.Zero, Size(size.width, 1.dp.toPx())) } else Modifier,
            ).clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(30.dp).background(colors.surface, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(15.dp), tint = iconTint)
        }
        Column(Modifier.weight(1f)) {
            GText(
                title,
                style = GTheme.typography.body.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Bold, lineHeight = 1.35.em),
                color = titleColor,
            )
            GText(hint, style = t4Style().copy(lineHeight = 1.35.em), color = colors.muted)
        }
        if (chevron) GIcon("chev", null, tint = colors.disabled, size = 13.dp)
    }
}

/**
 * `failScr`: 뒤로 아이콘만 있는 위 줄, 가운데에 꾸기 `f-q` 110·제목(19px 800)·설명(13px 흐림), 아래에 `.cta`와 `.cta2`를 쌓는다.
 * [linkLabel]이 있으면 그 아래에 파란 글자 링크(`.tbtn`)를 둔다(W51의 "루틴 직접 만들기").
 */
@Composable
internal fun RecommendFailContent(
    title: String,
    body: String,
    primaryLabel: String,
    onPrimary: () -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    secondaryLabel: String? = null,
    onSecondary: () -> Unit = {},
    linkLabel: String? = null,
    onLink: () -> Unit = {},
    appBarTitle: String = "",
    pose: String = "f-q",
) {
    Column(modifier.fillMaxSize().background(GTheme.colors.background)) {
        GAppBar(title = appBarTitle, onBack = onBack, modifier = Modifier.padding(horizontal = GTheme.spacing.gutter, vertical = 6.dp))
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = GTheme.spacing.gutter),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            GCharacter(pose, Modifier.size(110.dp), contentDescription = null)
            GText(title, style = failTitleStyle(), textAlign = TextAlign.Center)
            GText(
                body,
                style = GTheme.typography.body.copy(lineHeight = 1.55.em),
                color = GTheme.colors.muted,
                textAlign = TextAlign.Center,
            )
        }
        GFootBar(vertical = true) {
            GButton(primaryLabel, onPrimary)
            if (secondaryLabel != null) GButton(secondaryLabel, onSecondary, tone = GButtonTone.Neutral)
            if (linkLabel != null) TextLink(linkLabel, onLink, Modifier.height(24.dp))
        }
    }
}

/** `.tbtn`: 12.5px 600 #2E6DB4, 오른쪽에 12 크기 `chev` */
@Composable
internal fun TextLink(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
) {
    val ink = GTheme.colors.primaryInk
    Row(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier),
        horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GText(text, style = GTheme.typography.chip, color = ink, maxLines = 1)
        GIcon("chev", null, tint = ink, size = 12.dp)
    }
}

/**
 * W46 `savedScr`: 꾸기 `f-smile` 60과 "루틴 N개를 내 루틴에 저장했어요"(18px 700), 무게 0kg 안내, 루틴마다 "세부 설정",
 * 일정은 따로 정한다는 회색 카드와 "일정 잡기", 아래 "내 루틴 보기".
 */
@Composable
internal fun RecommendSavedContent(
    saved: List<SavedRoutineUi>,
    onBack: () -> Unit,
    onOpenRoutine: (Long) -> Unit,
    onOpenSchedule: () -> Unit,
    onOpenRoutines: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GTheme.colors
    Box(modifier.fillMaxSize().background(colors.background)) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, top = 6.dp, bottom = FOOT_SPACE.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GAppBar(title = stringResource(R.string.routine_recommend_title), onBack = onBack)
            Row(
                Modifier.padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GCharacter("f-smile", Modifier.size(60.dp), contentDescription = null)
                GText(
                    stringResource(R.string.w_rec_saved_title, saved.size),
                    style = GTheme.typography.body.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold, lineHeight = 1.35.em),
                )
            }
            GText(
                stringResource(R.string.w_rec_saved_body),
                style = GTheme.typography.body.copy(fontSize = 12.5.sp, lineHeight = 1.55.em),
                color = colors.subtleText,
            )
            Column(Modifier.fillMaxWidth().recCard().padding(start = 14.dp, end = 12.dp)) {
                saved.forEachIndexed { index, routine ->
                    SavedRow(routine, divided = index > 0) { onOpenRoutine(routine.id) }
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .recCard(color = colors.neutral, shadow = false)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GIcon("cal", null, size = 18.dp)
                GText(
                    stringResource(R.string.w_rec_saved_schedule_note),
                    Modifier.weight(1f),
                    style = GTheme.typography.body.copy(fontSize = 12.sp, lineHeight = 1.4.em),
                    color = colors.subtleText,
                )
                TextLink(stringResource(R.string.w_rec_saved_schedule), onOpenSchedule)
            }
        }
        GFootBar(Modifier.align(Alignment.BottomCenter)) {
            GButton(stringResource(R.string.w_rec_open_routines), onOpenRoutines)
        }
    }
}

/** `.lv` 높이 52: 루틴 이름(13.5px 700)과 종목 수·무게, 오른쪽 회색 알약 "세부 설정 >"(높이 32) */
@Composable
private fun SavedRow(
    routine: SavedRoutineUi,
    divided: Boolean,
    onDetail: () -> Unit,
) {
    val colors = GTheme.colors
    val line = colors.line
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .then(if (divided) Modifier.drawBehind { drawRect(line, Offset.Zero, Size(size.width, 1.dp.toPx())) } else Modifier),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            GText(
                routine.name,
                style = GTheme.typography.body.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Bold, lineHeight = 1.35.em),
            )
            GText(
                if (routine.zeroWeight) {
                    stringResource(R.string.w_rec_saved_meta_zero, routine.exerciseCount)
                } else {
                    stringResource(R.string.w_rec_exercise_count, routine.exerciseCount)
                },
                style = t4Style().copy(lineHeight = 1.35.em),
                color = colors.muted,
            )
        }
        TextLink(
            stringResource(R.string.w_rec_saved_detail),
            onDetail,
            Modifier
                .height(32.dp)
                .background(colors.neutral, CircleShape)
                .padding(horizontal = 10.dp),
            description = stringResource(R.string.w_rec_saved_detail_description, routine.name),
        )
    }
}

/**
 * 안내 한 줄과 단추를 세로로 쌓는 아래 고정 영역(`.foot` 세로, 위 26·옆 18·아래 26, 간격 6).
 * 위 26이 투명에서 배경색으로 바뀌는 구간이라 안내 글자가 목록과 겹쳐 보이지 않는다.
 */
@Composable
internal fun HintFoot(
    hint: String?,
    modifier: Modifier = Modifier,
    button: @Composable () -> Unit,
) {
    val background = GTheme.colors.background
    Column(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(0f to background.copy(alpha = 0f), HINT_FOOT_SOLID_FROM to background, 1f to background))
            .padding(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, top = 26.dp, bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (hint != null) {
            GText(hint, Modifier.fillMaxWidth(), style = t4Style(), color = GTheme.colors.muted, textAlign = TextAlign.Center)
        }
        button()
    }
}

/** 위 26 가운데 앞 18(안내 글자 위)까지만 투명해진다 */
private const val HINT_FOOT_SOLID_FROM = 0.12f

/** 화면 아래 고정 버튼 영역(`.foot` 12 + 52 + 26)에 가리지 않도록 목록 끝에 두는 여백 */
internal const val FOOT_SPACE = 96

private const val CARD_RADIUS = 18

/** `.fchip` 테두리 #DDE3EA */
private val FCHIP_RING = Color(0xFFDDE3EA)

/** 시트 안 카드 #F5F7FA */
private val SHEET_CARD = Color(0xFFF5F7FA)

/** 빼기 글자·아이콘 #C2476A */
internal val DANGER_INK = Color(0xFFC2476A)

/** 뺀 종목 칩 바탕 #EEF0F3과 글자 #C5CCD3. 막힌 칩과 같은 색이다 */
internal val REMOVED_CHIP = Color(0xFFEEF0F3)
internal val REMOVED_TEXT = Color(0xFFC5CCD3)

/** 시안 `ii('swap')`: 위는 오른쪽, 아래는 왼쪽 화살표 */
internal val SwapIcon: ImageVector = strokeIcon("swap", 2.2f, "M4 8h15l-3.5-3.5M20 16H5l3.5 3.5")

/** 시안 `ii('minc')`: 원 안의 가로줄 */
internal val MinusCircleIcon: ImageVector = strokeIcon("minc", 2.2f, "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18z", "M8 12h8")

/** 시안 `ii('info')`: 원 안의 i */
internal val InfoIcon: ImageVector = strokeIcon("info", 2.2f, "M12 3.5a8.5 8.5 0 1 0 0 17a8.5 8.5 0 1 0 0-17z", "M12 11v5M12 7.6v.4")

private fun strokeIcon(
    name: String,
    width: Float,
    vararg paths: String,
): ImageVector =
    ImageVector
        .Builder(name, 24.dp, 24.dp, 24f, 24f)
        .apply {
            paths.forEach { path ->
                addPath(
                    PathParser().parsePathString(path).toNodes(),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = width,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

/**
 * 받침이 있으면 "은", 없으면 "는". 한글은 끝 글자의 받침으로, 영문·숫자는 읽는 소리로 정한다("전신 A는", "분할 1은").
 * 정할 수 없으면 "는"이다.
 */
internal fun topicParticle(word: String): String {
    val last = word.trimEnd().lastOrNull() ?: return "는"
    val hasFinal =
        when {
            last in '가'..'힣' -> (last - '가') % JONGSEONG_COUNT != 0
            last.uppercaseChar() in "LMNR" -> true
            last in "013678" -> true
            else -> false
        }
    return if (hasFinal) "은" else "는"
}

private const val JONGSEONG_COUNT = 28

/** "11월 2일(월)". 서버가 준 +09:00 날짜 그대로다. 앱이 한국어만 내므로 요일도 한국어로 쓴다 */
@Composable
internal fun resetDateLabel(date: LocalDate): String =
    date.format(DateTimeFormatter.ofPattern(stringResource(R.string.ai_reset_date_pattern), Locale.KOREAN))

@Composable
internal fun bodyPartLabel(bodyPart: BodyPart): String =
    stringResource(
        when (bodyPart) {
            BodyPart.LOWER_BODY -> R.string.exercise_body_lower
            BodyPart.BACK -> R.string.exercise_body_back
            BodyPart.CHEST -> R.string.exercise_body_chest
            BodyPart.SHOULDER -> R.string.exercise_body_shoulder
            BodyPart.ARM -> R.string.exercise_body_arm
            BodyPart.CORE -> R.string.exercise_body_core
            BodyPart.CARDIO -> R.string.exercise_body_cardio
        },
    )
