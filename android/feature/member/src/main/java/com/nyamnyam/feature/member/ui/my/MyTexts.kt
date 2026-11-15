package com.nyamnyam.feature.member.ui.my

import com.nyamnyam.feature.member.data.model.HealthGoal
import com.nyamnyam.feature.member.data.model.ProfileAvatar
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.LocalDate
import java.time.Period
import java.util.Locale

/**
 * 마이 화면 문구. 화면 설계 my를 따르고, 모든 문구는 해요체다. 목표 이름은 온보딩과 같아 `OnboardingTexts`를 쓰고,
 * 프로필 불러오기 안내는 프로필 화면과 같아 `ProfileTexts`를 쓴다.
 */
internal object MyTexts {
    const val TITLE = "마이"
    const val EDIT_PROFILE = "프로필 수정"
    const val GOAL = "목표"
    const val DAILY_TARGET = "하루 목표"
    const val WEIGHT = "몸무게"

    /** 프로필 그림의 이름. 그림의 대체 텍스트이자 고르기 시트의 선택지 이름이다. 모두 "꾸기"가 들어간다(규격 7.5) */
    fun avatarName(avatar: ProfileAvatar): String =
        when (avatar) {
            ProfileAvatar.FRONT -> "기본 꾸기"
            ProfileAvatar.IDLE -> "눈 뜬 꾸기"
            ProfileAvatar.SMILE -> "웃는 꾸기"
            ProfileAvatar.SPARK -> "반짝이는 꾸기"
            ProfileAvatar.WINK -> "윙크하는 꾸기"
            ProfileAvatar.WOW -> "놀란 꾸기"
            ProfileAvatar.CALM -> "차분한 꾸기"
            ProfileAvatar.CURIOUS -> "궁금한 꾸기"
        }

    /** 아직 값이 없는 요약 칸. 화면에는 줄표를, 스크린 리더에는 문장을 보인다 */
    const val NOT_READY_VALUE = "—"
    const val NOT_READY_SPOKEN = "아직 준비 중이에요"

    /** 현재 몸무게를 읽지 못해 "—"인 칸을 스크린 리더가 읽는 말(S15P31E101-237 리뷰 3) */
    const val WEIGHT_UNAVAILABLE_SPOKEN = "몸무게를 불러오지 못했어요"
    const val MY_INFO = "내 정보"
    const val EDIT_GOAL = "내 목표 수정"
    const val BODY_INFO = "신체 정보"

    /** Coaching의 목표 칼로리 화면 입구(S15P31E101-604) */
    const val TARGET_CALORIE = "목표 칼로리"

    /** 체중 기록 화면 입구. 화면 설계 my의 "신체 정보" 아래 한 줄(추천안 12, S15P31E101-71) */
    const val WEIGHT_RECORDS = "체중 기록"
    const val LOGOUT = "로그아웃"
    const val LOGGING_OUT = "로그아웃하는 중"

    /** 로그아웃 확인. 팀 공통의 가운데 대화상자 형식이다(S15P31E101-701) */
    const val LOGOUT_CONFIRM_TITLE = "로그아웃할까요?"
    const val LOGOUT_CONFIRM_BODY = "다시 로그인하기 전에는 기록을 보거나 쓸 수 없어요"
    const val LOGOUT_CONFIRM = "로그아웃"
    const val LOGOUT_CANCEL = "취소"

    /** 탈퇴 입구(화면 설계 my-leave의 "탈퇴하기", S15P31E101-286) */
    const val WITHDRAW = "탈퇴하기"
    const val REFRESH_FAILED = "바뀐 프로필을 불러오지 못했어요. 연결을 확인하고 다시 시도해 주세요"

    fun version(name: String): String = "버전 $name"

    /** 서버 값 `163.00`을 `163cm`로 보여 준다. 프로필 입력란과 같이 끝의 0을 지운다 */
    fun heightCm(value: BigDecimal): String = "${plain(value)}cm"

    /** 현재 몸무게. 읽지 못했으면 [NOT_READY_VALUE]다 */
    fun weightKg(value: BigDecimal?): String = value?.let { "${plain(it)}kg" } ?: NOT_READY_VALUE

    /** 하루 목표 칼로리. 예: `1,850kcal`. 읽지 못했으면 [NOT_READY_VALUE]다 */
    fun dailyTargetKcal(value: Int?): String =
        value?.let { "${NumberFormat.getIntegerInstance(Locale.KOREA).format(it)}kcal" } ?: NOT_READY_VALUE

    /** 신체 정보 줄의 설명. 예: `163cm · 61.4kg` */
    fun bodySummary(
        height: BigDecimal,
        weight: BigDecimal?,
    ): String = "${heightCm(height)} · ${weightKg(weight)}"

    /** 머리 카드 연필 버튼의 화면 읽기 이름(S15P31E101-624) */
    const val EDIT_PROFILE_SPOKEN = "프로필 그림과 닉네임 고치기"

    /** 신체 정보 카드 제목. 건강 목표도 이 카드에서 보고 고친다(S15P31E101-624 D4) */
    const val BODY_CARD = "목표·신체 정보"
    const val BODY_CARD_EDIT = "목표와 신체 정보 고치기"
    const val HEALTH_GOAL = "건강 목표"
    const val HEIGHT = "키"
    const val AGE = "나이"
    const val ACTIVITY = "활동량"

    /** 배지 자리를 :app이 꽂지 않았을 때의 줄 */
    const val BADGES = "배지 모음"
    const val NOTIFICATION_SETTINGS = "알림 설정"

    /** 체중 타일의 이름. 값은 가장 최근 체중 기록이다(REQ-MEMBER-08) */
    const val WEIGHT_NOW = "지금 체중"
    const val SAME_AS_START = "가입 때와 같아요"

    /** 큰 숫자 옆에 작게 붙는 단위 */
    const val KCAL = "kcal"
    const val KG = "kg"

    /** 타일의 큰 숫자. 단위는 따로 작게 그린다. 예: `1,488` */
    fun kcalNumber(value: Int?): String = value?.let { NumberFormat.getIntegerInstance(Locale.KOREA).format(it) } ?: NOT_READY_VALUE

    /** 타일의 큰 숫자. 예: `62.4` */
    fun weightNumber(value: BigDecimal?): String = value?.let(::plain) ?: NOT_READY_VALUE

    /** 만 나이. 예: `만 28세` */
    fun age(
        birthDate: LocalDate,
        today: LocalDate,
    ): String = "만 ${Period.between(birthDate, today).years}세"

    /**
     * 시작 체중에서 지금 체중까지의 변화(S15P31E101-624 D3). 지금 체중을 읽지 못했으면 null이다.
     * 0.1kg보다 작은 차이는 같은 것으로 본다. 화면이 소수 한 자리까지만 보이기 때문이다
     */
    fun weightChange(
        startKg: BigDecimal,
        latestKg: BigDecimal?,
    ): WeightChange? {
        if (latestKg == null) return null
        val diff = (latestKg - startKg).setScale(1, RoundingMode.HALF_UP)
        return WeightChange(
            diffKg = diff,
            direction =
                when (diff.signum()) {
                    -1 -> WeightDirection.DOWN
                    1 -> WeightDirection.UP
                    else -> WeightDirection.FLAT
                },
        )
    }

    /**
     * 변화 한 줄. 예: `−0.6kg`, `+1.2kg`, `가입 때와 같아요`. 기준은 아래 [startWeight] 줄이 알린다.
     * "시작"이라고만 쓰면 언제인지 알 수 없어 "가입 때"라고 쓴다(S15P31E101-624 D9)
     */
    fun weightChangeLabel(change: WeightChange): String =
        when (change.direction) {
            WeightDirection.DOWN -> "−${plain(change.diffKg.abs())}kg"
            WeightDirection.UP -> "+${plain(change.diffKg.abs())}kg"
            WeightDirection.FLAT -> SAME_AS_START
        }

    /** 변화 한 줄을 화면 읽기가 읽는 문장. 빼기 기호를 읽지 않게 풀어 쓴다 */
    fun weightChangeSpoken(change: WeightChange): String {
        val diff = "${plain(change.diffKg.abs())}킬로그램"
        return when (change.direction) {
            WeightDirection.DOWN -> "가입 때보다 $diff 줄었어요"
            WeightDirection.UP -> "가입 때보다 $diff 늘었어요"
            WeightDirection.FLAT -> SAME_AS_START
        }
    }

    /** 변화의 기준. 예: `가입 때 63kg` */
    fun startWeight(startKg: BigDecimal): String = "가입 때 ${plain(startKg)}kg"

    /**
     * 알림 줄의 값. 이 줄은 앱이 아니라 기기의 알림 설정을 연다. 그래서 어디로 가는지와 지금 상태를 함께 쓴다(S15P31E101-624 D9).
     * 상태를 모르면 가는 곳만 쓴다
     */
    fun notificationState(enabled: Boolean?): String =
        when (enabled) {
            true -> "기기 설정 · 켜짐"
            false -> "기기 설정 · 꺼짐"
            null -> "기기 설정"
        }

    /** 변화가 건강 목표의 방향과 맞는지. 감량은 줄어야, 근력 키우기는 늘어야, 유지는 그대로여야 맞다 */
    fun onTrack(
        goal: HealthGoal,
        direction: WeightDirection,
    ): Boolean =
        when (goal) {
            HealthGoal.LOSE -> direction == WeightDirection.DOWN
            HealthGoal.MAINTAIN -> direction == WeightDirection.FLAT
            HealthGoal.GAIN -> direction == WeightDirection.UP
        }

    private fun plain(value: BigDecimal): String = value.stripTrailingZeros().toPlainString()
}

/** 시작 체중에서 지금 체중까지 어느 쪽으로 움직였는지 */
internal enum class WeightDirection { DOWN, FLAT, UP }

/**
 * 시작 체중 대비 변화.
 *
 * @property diffKg 지금 체중에서 시작 체중을 뺀 값. 소수 한 자리다
 */
internal data class WeightChange(
    val diffKg: BigDecimal,
    val direction: WeightDirection,
)
