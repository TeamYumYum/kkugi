package com.nyamnyam.feature.member.ui.onboarding

import com.nyamnyam.feature.member.data.model.ActivityLevel
import com.nyamnyam.feature.member.data.model.BirthDateError
import com.nyamnyam.feature.member.data.model.Gender
import com.nyamnyam.feature.member.data.model.HealthGoal
import com.nyamnyam.feature.member.data.model.MeasureError
import com.nyamnyam.feature.member.data.model.Nickname
import com.nyamnyam.feature.member.data.model.NicknameError
import com.nyamnyam.feature.member.data.model.errorOrNull
import java.text.NumberFormat
import java.util.Locale

/**
 * 온보딩 문구. 화면 설계의 ob-goal·ob-body·ob-activity·ob-nick·ob-meet 문구를 따르고, 모든 문구는 해요체다.
 * 건강 목표의 "증량"은 화면 설계의 "근력 키우기" 문구를 임시로 쓴다(플랜 7장 Q2, 디자인 담당 확인 대기).
 */
internal object OnboardingTexts {
    fun stepLabel(step: OnboardingStep): String? = step.progress?.let { "$it/${OnboardingStep.PROGRESS_TOTAL}" }

    fun healthGoalTitle(goal: HealthGoal): String =
        when (goal) {
            HealthGoal.LOSE -> "체중 감량"
            HealthGoal.MAINTAIN -> "지금 체중 유지"
            HealthGoal.GAIN -> "근력 키우기"
        }

    fun healthGoalDescription(goal: HealthGoal): String =
        when (goal) {
            HealthGoal.LOSE -> "천천히, 일주일에 0.5kg씩"
            HealthGoal.MAINTAIN -> "먹은 만큼 움직이기"
            HealthGoal.GAIN -> "단백질을 넉넉히, 루틴은 점진적으로"
        }

    fun genderLabel(gender: Gender): String =
        when (gender) {
            Gender.MALE -> "남성"
            Gender.FEMALE -> "여성"
        }

    fun activityTitle(level: ActivityLevel): String =
        when (level) {
            ActivityLevel.SEDENTARY -> "거의 앉아 있어요"
            ActivityLevel.LIGHT -> "가볍게 움직여요"
            ActivityLevel.MODERATE -> "보통이에요"
            ActivityLevel.ACTIVE -> "활동적이에요"
            ActivityLevel.VERY_ACTIVE -> "매우 활동적이에요"
        }

    fun activityDescription(level: ActivityLevel): String =
        when (level) {
            ActivityLevel.SEDENTARY -> "사무직, 운동은 거의 안 해요"
            ActivityLevel.LIGHT -> "주 1~3회 가벼운 운동"
            ActivityLevel.MODERATE -> "주 3~5회 중강도 운동"
            ActivityLevel.ACTIVE -> "주 6~7회 고강도 운동"
            ActivityLevel.VERY_ACTIVE -> "하루 2회 운동이나 육체 노동"
        }

    /** 생년월일 숫자에 점을 넣는다. `19980314` -> `1998.03.14`, `199803` -> `1998.03` */
    fun birthDateDisplay(digits: String): String =
        buildString {
            digits.forEachIndexed { index, char ->
                if (index == 4 || index == 6) append('.')
                append(char)
            }
        }

    const val HEALTH_GOAL_MISSING = "건강 목표를 골라 주세요"
    const val GENDER_MISSING = "성별을 골라 주세요"
    const val ACTIVITY_LEVEL_MISSING = "하루 활동량을 골라 주세요"

    fun birthDateError(error: BirthDateError): String =
        when (error) {
            BirthDateError.REQUIRED -> "생년월일을 입력해 주세요"
            BirthDateError.INVALID_FORMAT -> "생년월일을 숫자 8자리로 입력해 주세요"
            BirthDateError.NONEXISTENT_DATE -> "없는 날짜예요. 다시 확인해 주세요"
            BirthDateError.TOO_EARLY -> "1900년 1월 1일부터 입력할 수 있어요"
            BirthDateError.FUTURE -> "오늘 이후 날짜는 입력할 수 없어요"
            BirthDateError.TOO_YOUNG -> "만 14세 이상만 가입할 수 있어요"
        }

    /** 키 칸에서 걸러진 이유. 무엇을 잘못 적었는지 하나씩 알린다(S15P31E101-741) */
    fun heightInputLimit(raw: String): String? = inputLimit(decimalLimit(raw, HEIGHT_FRACTION_DIGITS), "250cm", "둘째")

    /** 몸무게 칸에서 걸러진 이유 */
    fun weightInputLimit(raw: String): String? = inputLimit(decimalLimit(raw, WEIGHT_FRACTION_DIGITS), "300kg", "첫째")

    private fun inputLimit(
        limit: DecimalLimit?,
        max: String,
        place: String,
    ): String? =
        when (limit) {
            DecimalLimit.NOT_NUMBER -> "숫자와 소수점만 적을 수 있어요"
            DecimalLimit.TOO_MANY_DIGITS -> "${max}까지 적을 수 있어요"
            DecimalLimit.TOO_MANY_DECIMALS -> "소수 $place 자리까지 적을 수 있어요"
            null -> null
        }

    fun heightError(error: MeasureError): String = measureError(error, name = "키", range = "100~250cm")

    fun weightError(error: MeasureError): String = measureError(error, name = "몸무게", range = "20~300kg")

    private fun measureError(
        error: MeasureError,
        name: String,
        range: String,
    ): String =
        when (error) {
            MeasureError.REQUIRED -> "${name}를 입력해 주세요"
            MeasureError.INVALID_FORMAT -> "숫자로 입력해 주세요"
            MeasureError.OUT_OF_RANGE -> "$range 사이로 입력해 주세요"
        }

    /** 닉네임 오류. 길이를 넘으면 정리한 뒤 지금 몇 자인지 함께 알려 준다(화면 설계 ob-nick). */
    fun nicknameError(
        error: NicknameError,
        nickname: String,
    ): String =
        when (error) {
            NicknameError.REQUIRED -> "닉네임을 입력해 주세요"
            NicknameError.TOO_SHORT -> "${Nickname.MIN_LENGTH}자 이상 입력해 주세요"
            NicknameError.TOO_LONG -> "${Nickname.MAX_LENGTH}자까지 쓸 수 있어요. 지금 ${Nickname.length(nickname)}자예요"
            NicknameError.INVALID_CHARACTER -> "줄바꿈이나 탭, 깨진 문자는 쓸 수 없어요"
        }

    /** 치는 동안 알리는 닉네임 오류. 너무 길거나 쓸 수 없는 글자만 바로 알리고, 짧은 것은 다 쓰기 전이라 저장할 때 알린다(S15P31E101-742) */
    fun nicknameLiveError(nickname: String): String? =
        Nickname
            .check(nickname)
            .errorOrNull()
            ?.takeIf { it == NicknameError.TOO_LONG || it == NicknameError.INVALID_CHARACTER }
            ?.let { nicknameError(it, nickname) }

    /** 12자를 넘는 글자를 쳐서 막혔을 때(S15P31E101-742) */
    const val NICKNAME_LIMIT = "닉네임은 12자까지 쓸 수 있어요"

    /** 닉네임 칸 끝에 보이는 글자 수 */
    fun nicknameCount(nickname: String): String = "${Nickname.length(nickname)}/${Nickname.MAX_LENGTH}"

    fun nicknameDescription(hasSuggestedNickname: Boolean): String =
        if (hasSuggestedNickname) {
            "가입한 계정의 이름을 미리 넣어 뒀어요. 나중에 마이에서 바꿀 수 있어요."
        } else {
            "나중에 마이에서 바꿀 수 있어요."
        }

    fun meetTitle(nickname: String): String = "$nickname 님의 꾸기가 태어났어요"

    /** 마지막 단계의 하루 목표. 예: `1,850kcal`(화면 설계 ob-meet) */
    fun dailyTargetKcal(value: Int): String = "${NumberFormat.getIntegerInstance(Locale.KOREA).format(value)}kcal"

    const val SUBMIT_FAILED = "저장하지 못했어요. 연결을 확인하고 다시 시도해 주세요"
    const val RETRY = "다시 시도"
    const val LOGIN_REQUIRED = "로그인이 만료됐어요. 다시 로그인해 주세요"
    const val LOGIN = "로그인"
}
