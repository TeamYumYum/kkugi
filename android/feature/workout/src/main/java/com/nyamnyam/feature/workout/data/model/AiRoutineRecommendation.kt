package com.nyamnyam.feature.workout.data.model

import java.time.OffsetDateTime

/** AI 추천 설문의 운동 방식(REQ-WORKOUT-01). enum 이름은 계약 값과 같다. [ANY]는 상관없음 */
enum class AiStyle { FULL_BODY, SPLIT, ANY }

/** 설문의 목표. [CUSTOM]이면 메모를 함께 보낸다 */
enum class AiGoal { STRENGTH, WEIGHT_LOSS, ENDURANCE, HEALTH, CUSTOM }

/** 통증이나 불편한 곳. [CUSTOM]이면 메모를 함께 보낸다 */
enum class DiscomfortArea { NECK, SHOULDER, ELBOW, WRIST, LOWER_BACK, KNEE, ANKLE, CUSTOM }

enum class SessionLength { UP_TO_30, FROM_30_TO_45, FROM_45_TO_60, OVER_60 }

enum class Experience { NONE, UNDER_6_MONTHS, FROM_6_MONTHS_TO_2_YEARS, OVER_2_YEARS }

/** 보낼 설문(계약 `AiRoutineRecommendationRequest`). 메모는 해당 항목이 CUSTOM일 때만 보낸다 */
data class AiRoutineSurvey(
    val timesPerWeek: Int,
    val style: AiStyle,
    val goal: AiGoal,
    val goalNote: String = "",
    val focusBodyParts: Set<BodyPart> = emptySet(),
    val excludedBodyParts: Set<BodyPart> = emptySet(),
    val discomfortAreas: Set<DiscomfortArea> = emptySet(),
    val discomfortNote: String = "",
    val sessionLength: SessionLength,
    val experience: Experience,
    val freeText: String = "",
)

/**
 * 이번 주 사용 현황. [resetsAt]은 다음 월요일 0시(+09:00)다.
 * [recommendationIds]는 이번 주에 받은 추천 ID다. 보내기 전 집합과 비교해 응답을 잃은 추천을 찾는다(기기 시계를 쓰지 않는다)
 */
data class AiRoutineUsage(
    val remainingCount: Int,
    val resetsAt: OffsetDateTime,
    val recommendationIds: Set<Long> = emptySet(),
)

/**
 * 받은 AI 추천. [comment]는 추천 받기 응답에만 있고 다시 보기에서는 null이다.
 * [routines]는 규칙 추천과 같은 모양이라 화면의 카드를 함께 쓴다.
 */
data class AiRecommendation(
    val id: Long,
    val needsMedicalNotice: Boolean,
    val comment: String?,
    val remainingCount: Int,
    val routines: List<RecommendedRoutine>,
)

/** 추천 받기 결과(플랜 S15P31E101-575 결정 3). 응답을 잃었어도 보내기 전에 없던 추천을 찾으면 [Success]다(결정 4) */
sealed interface AiRecommendOutcome {
    data class Success(
        val recommendationId: Long,
        val remainingCount: Int,
    ) : AiRecommendOutcome

    /** 429. [resetsAt]은 사용 현황을 읽지 못하면 null이다 */
    data class LimitExceeded(
        val resetsAt: OffsetDateTime?,
    ) : AiRecommendOutcome

    /** 409. 같은 회원의 추천이 진행 중이고 새 추천도 아직 없다. 잠시 뒤 다시 확인한다 */
    data object InProgress : AiRecommendOutcome

    /** 400. 화면 검사로 막지 못한 설문 조건(예: 집중할 부위의 후보가 없음). 다시 보내도 같으므로 설문을 고치게 한다 */
    data object Invalid : AiRecommendOutcome

    /**
     * 503·504·시간 초과·연결 끊김과 그 밖의 오류.
     * [notCounted]는 서버가 만들지 않았다고 답했고(503) 사용 현황에도 새 추천이 없음을 확인했을 때만 참이다.
     * 거짓이면 서버가 아직 만들고 있을 수 있어, 다시 시도할 때 먼저 찾아본다
     */
    data class Failed(
        val notCounted: Boolean,
    ) : AiRecommendOutcome
}

/**
 * 서버와 같은 공백 판정(서버 `filled`: `Character.isWhitespace || isSpaceChar || U+0085`).
 * Kotlin `isWhitespace`가 앞의 둘을 합친 것이라 NBSP(U+00A0)·U+3000도 공백이다. 직접 입력이 이것뿐이면 비었다고 본다
 */
internal fun Char.isServerBlank(): Boolean = isWhitespace() || this == NEXT_LINE

/** U+0085(NEL). Kotlin `isWhitespace`는 이 글자를 공백으로 보지 않지만 서버는 본다 */
private const val NEXT_LINE = '\u0085'

internal fun String.isServerBlank(): Boolean = all { it.isServerBlank() }

internal fun String.trimServerBlank(): String = trim { it.isServerBlank() }

/**
 * 설문을 나갔다 다시 열어도 남는 입력 초안(S15P31E101-735). 목표와 경력은 고르기 전이면 null이다.
 * 앱이 켜져 있는 동안만 Repository가 들고 있고, 로그아웃·탈퇴 때 지운다
 */
data class AiSurveyDraft(
    val timesPerWeek: Int,
    val style: AiStyle,
    val goal: AiGoal?,
    val goalNote: String,
    val focus: Set<BodyPart>,
    val excluded: Set<BodyPart>,
    val discomfort: Set<DiscomfortArea>,
    val discomfortNote: String,
    val sessionLength: SessionLength,
    val experience: Experience?,
    val freeText: String,
)
