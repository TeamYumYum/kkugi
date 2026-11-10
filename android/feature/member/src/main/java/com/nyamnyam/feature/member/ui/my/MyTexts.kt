package com.nyamnyam.feature.member.ui.my

import com.nyamnyam.feature.member.data.model.ProfileAvatar
import java.math.BigDecimal
import java.text.NumberFormat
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

    private fun plain(value: BigDecimal): String = value.stripTrailingZeros().toPlainString()
}
