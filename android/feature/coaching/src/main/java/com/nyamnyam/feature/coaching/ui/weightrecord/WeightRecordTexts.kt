package com.nyamnyam.feature.coaching.ui.weightrecord

import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.LocalDate

/** 체중 화면 문구. 화면 설계 `coach-weight`를 따르고, 모든 문구는 해요체다. 숫자에 따라 달라지는 문장은 여기서 만들어 단위 테스트한다. */
internal object WeightRecordTexts {
    const val TITLE = "체중"
    const val RECENT = "최근 기록"
    const val EMPTY = "아직 기록이 없어요. 오늘 체중을 기록해 보세요."
    const val LOAD_FAILED = "기록을 불러오지 못했어요"
    const val RETRY = "다시 시도"
    const val TODAY_LABEL = "오늘 체중"
    const val RECORD = "기록"
    const val SAVING = "기록하는 중"
    const val SAVED = "기록했어요"
    const val REPLACED = "바꿨어요"
    const val SAVE_NETWORK_FAILED = "연결을 확인해 주세요"
    const val SAVE_FAILED = "저장하지 못했어요. 다시 시도해 주세요"
    const val UNIT = "kg"

    /** 조절기 버튼을 TalkBack이 읽는 이름 */
    const val DECREASE = "0.1킬로그램 줄이기"
    const val INCREASE = "0.1킬로그램 늘리기"

    /** 조절기 가운데 숫자를 눌렀을 때의 동작 이름 */
    const val TYPE_DIRECTLY = "직접 입력"

    /** 오늘 기록이 있을 때 조절기 위에 보이는 안내(Q-COACH-15). 예: `오늘 기록 67.6kg을 바꿔요` */
    fun replaceNotice(todayKg: BigDecimal): String = "오늘 기록 ${weightKg(todayKg)}을 바꿔요"

    fun inputError(error: WeightError): String =
        when (error) {
            WeightError.REQUIRED -> "체중을 입력해 주세요"
            WeightError.INVALID_FORMAT -> "숫자로 입력해 주세요"
            WeightError.OUT_OF_RANGE -> "20kg 이상 300kg 이하로 입력해 주세요"
        }

    fun saveError(error: WeightSaveError): String =
        when (error) {
            WeightSaveError.OUT_OF_RANGE -> inputError(WeightError.OUT_OF_RANGE)
            WeightSaveError.INVALID -> "값을 확인해 주세요"
            WeightSaveError.DATE_IN_FUTURE -> "기기 날짜가 맞는지 확인해 주세요. 오늘 날짜로만 기록할 수 있어요"
        }

    /** `67.6kg`. 끝의 0은 지우되 소수 첫째 자리는 남긴다 */
    fun weightKg(value: BigDecimal): String = "${WeightInput.display(value)}$UNIT"

    /** 스크린 리더용. `67.6킬로그램` */
    fun weightSpoken(value: BigDecimal): String = "${WeightInput.display(value)}킬로그램"

    /** 목록 줄의 날짜. `10월 7일 (수)` */
    fun dateLabel(date: LocalDate): String = "${date.monthValue}월 ${date.dayOfMonth}일 (${dayShortName(date.dayOfWeek)})"

    /** 스크린 리더용. `10월 7일 수요일` */
    fun dateSpoken(date: LocalDate): String = "${date.monthValue}월 ${date.dayOfMonth}일 ${dayShortName(date.dayOfWeek)}요일"

    private fun dayShortName(day: DayOfWeek): String =
        when (day) {
            DayOfWeek.MONDAY -> "월"
            DayOfWeek.TUESDAY -> "화"
            DayOfWeek.WEDNESDAY -> "수"
            DayOfWeek.THURSDAY -> "목"
            DayOfWeek.FRIDAY -> "금"
            DayOfWeek.SATURDAY -> "토"
            DayOfWeek.SUNDAY -> "일"
        }
}
