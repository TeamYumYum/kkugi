package com.nyamnyam.feature.workout.ui.airecommend

import com.nyamnyam.feature.workout.data.model.AiGoal
import com.nyamnyam.feature.workout.data.model.AiRoutineSurvey
import com.nyamnyam.feature.workout.data.model.AiStyle
import com.nyamnyam.feature.workout.data.model.AiSurveyDraft
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.DiscomfortArea
import com.nyamnyam.feature.workout.data.model.Experience
import com.nyamnyam.feature.workout.data.model.SessionLength
import com.nyamnyam.feature.workout.data.model.isServerBlank
import java.time.LocalDate

/** 설문 입력(REQ-WORKOUT-01 표). 목표와 경력은 고르기 전이면 null이다 */
data class AiSurveyInput(
    val timesPerWeek: Int,
    val style: AiStyle = AiStyle.ANY,
    val goal: AiGoal? = null,
    val goalNote: String = "",
    val focus: Set<BodyPart> = emptySet(),
    val excluded: Set<BodyPart> = emptySet(),
    val discomfort: Set<DiscomfortArea> = emptySet(),
    val discomfortNote: String = "",
    val sessionLength: SessionLength = SessionLength.FROM_45_TO_60,
    val experience: Experience? = null,
    val freeText: String = "",
) {
    fun parts(group: PartGroup) = if (group == PartGroup.FOCUS) focus else excluded

    /** 같은 부위를 양쪽에 고를 수 없다. 반대쪽에 고른 부위는 비활성이다(결정 7) */
    fun isPartEnabled(
        group: PartGroup,
        part: BodyPart,
    ) = part !in parts(group.other)

    /** 모든 부위를 빼면 남는 후보가 없어 서버가 400으로 거절한다(리뷰 F5) */
    val excludesEverything: Boolean get() = excluded.containsAll(BodyPart.entries)

    /**
     * 서버가 400으로 거절할 설문은 null이다. "직접 입력"을 골랐으면 메모가 서버 기준 공백(NBSP·U+3000·U+0085 포함)뿐이면 안 된다(리뷰 F3)
     */
    fun toSurvey(): AiRoutineSurvey? {
        val goal = goal ?: return null
        val experience = experience ?: return null
        if (goal == AiGoal.CUSTOM && goalNote.isServerBlank()) return null
        if (DiscomfortArea.CUSTOM in discomfort && discomfortNote.isServerBlank()) return null
        if (excludesEverything) return null
        return AiRoutineSurvey(
            timesPerWeek = timesPerWeek,
            style = style,
            goal = goal,
            goalNote = goalNote,
            focusBodyParts = focus,
            excludedBodyParts = excluded,
            discomfortAreas = discomfort,
            discomfortNote = discomfortNote,
            sessionLength = sessionLength,
            experience = experience,
            freeText = freeText,
        )
    }
}

enum class PartGroup {
    FOCUS,
    EXCLUDED,
    ;

    val other: PartGroup get() = if (this == FOCUS) EXCLUDED else FOCUS
}

/** EDITING 입력 중, SUBMITTING 꾸기가 만드는 중이거나 이전 요청의 결과를 찾는 중(결정 8), FAILED 받지 못함(결정 10) */
enum class SurveyPhase { EDITING, SUBMITTING, FAILED }

/**
 * 실패 화면의 안내(리뷰 F1). NOT_COUNTED 서버가 만들지 않았고 새 추천도 없음을 확인함(횟수 그대로라고 말한다),
 * UNCONFIRMED 만들어졌는지 모름(다시 시도하면 먼저 찾는다), IN_PROGRESS 409 이미 만드는 중
 */
enum class SurveyFailure { NOT_COUNTED, UNCONFIRMED, IN_PROGRESS }

/**
 * @property limitReached 이번 주 횟수를 다 썼다. 제출을 막고 [resetsOn]을 안내한다(결정 10). 날짜를 모르면 [resetsOn]은 null이다
 * @property openRecommendationId 결과 화면으로 가라는 한 번짜리 이벤트
 * @property invalid 서버가 400으로 거절했다. 다시 보내도 같으므로 설문을 고치라고 안내한다(리뷰 F5). 입력을 바꾸면 사라진다
 * @property weeklyTimes 주간 목표에서 가져온 주 횟수. 지금 값과 같으면 "주간 목표에서 가져왔어요"를 적는다(시안 W48a-1)
 * @property profileGoal 건강 목표에서 가져온 목표. 지금 값과 같으면 "건강 목표에서 가져왔어요"를 적는다
 */
data class AiRoutineSurveyUiState(
    val input: AiSurveyInput,
    val weeklyTimes: Int? = null,
    val profileGoal: AiGoal? = null,
    val phase: SurveyPhase = SurveyPhase.EDITING,
    val failure: SurveyFailure = SurveyFailure.NOT_COUNTED,
    val invalid: Boolean = false,
    val remainingCount: Int? = null,
    val limitReached: Boolean = false,
    val resetsOn: LocalDate? = null,
    val openRecommendationId: Long? = null,
) {
    val canSubmit: Boolean get() = phase == SurveyPhase.EDITING && !limitReached && input.toSurvey() != null
}

/** 상체 전체는 가슴·등·어깨·팔이다(REQ-WORKOUT-01) */
internal val UPPER_BODY = setOf(BodyPart.CHEST, BodyPart.BACK, BodyPart.SHOULDER, BodyPart.ARM)

internal const val NOTE_MAX = 30
internal const val FREE_TEXT_MAX = 200

/** 설문 입력을 Repository 초안으로 옮긴다(S15P31E101-735) */
internal fun AiSurveyInput.toDraft() =
    AiSurveyDraft(
        timesPerWeek = timesPerWeek,
        style = style,
        goal = goal,
        goalNote = goalNote,
        focus = focus,
        excluded = excluded,
        discomfort = discomfort,
        discomfortNote = discomfortNote,
        sessionLength = sessionLength,
        experience = experience,
        freeText = freeText,
    )

/** Repository 초안을 설문 입력으로 되돌린다 */
internal fun AiSurveyDraft.toInput() =
    AiSurveyInput(
        timesPerWeek = timesPerWeek,
        style = style,
        goal = goal,
        goalNote = goalNote,
        focus = focus,
        excluded = excluded,
        discomfort = discomfort,
        discomfortNote = discomfortNote,
        sessionLength = sessionLength,
        experience = experience,
        freeText = freeText,
    )
