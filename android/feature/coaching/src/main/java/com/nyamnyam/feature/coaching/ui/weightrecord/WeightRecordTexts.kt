package com.nyamnyam.feature.coaching.ui.weightrecord

import com.nyamnyam.feature.coaching.data.model.WeightRecord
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

    /** 화면 문구(S15P31E101-604 D7) */
    const val LOADING = "체중 기록을 불러오는 중이에요"
    const val TAG_DONE = "오늘 기록했어요"
    const val TAG_TODO = "아직 기록 전"
    const val TAP_TO_TYPE = "숫자를 눌러 직접 입력"
    const val NO_VALUE = "숫자를 눌러 체중을 입력해 주세요"

    /**
     * 숫자 자리에서 바로 고치는 중일 때의 안내(S15P31E101-604). 화면에는 완료 버튼이 없으므로 키보드의 키라고 밝힌다(S15P31E101-626 D7).
     * 이 줄이 두 줄이 되면 기록 버튼이 밀린다. 그래서 보는 중의 안내([TAP_TO_TYPE])와 비슷한 길이로 짧게 쓴다.
     */
    const val EDITING_HINT = "키보드의 완료(✓)를 눌러요"

    /** 그래프 절(S15P31E101-604) */
    const val TREND = "체중 변화"
    const val CHART_HINT = "그래프를 누르면 그날 체중이 보여요"
    const val CHART_EMPTY = "이 기간에는 기록이 없어요"
    const val CHART_SINGLE = "기록이 더 쌓이면 변화가 선으로 보여요"

    /** 화면 읽기가 그래프의 기록을 하나씩 넘겨 듣는 동작 이름 */
    const val PREVIOUS_RECORD = "이전 기록 듣기"
    const val NEXT_RECORD = "다음 기록 듣기"

    const val SAVE = "오늘 체중 기록"
    const val SAVE_REPLACE = "오늘 기록 바꾸기"
    const val PURPOSE = "체중 기록은 매주 목표 칼로리를 맞추는 데 쓰여요"
    const val TODAY = "오늘"

    fun periodLabel(period: WeightPeriod): String =
        when (period) {
            WeightPeriod.MONTH_1 -> "1개월"
            WeightPeriod.MONTH_3 -> "3개월"
            WeightPeriod.MONTH_6 -> "6개월"
            WeightPeriod.YEAR_1 -> "1년"
        }

    /** 화면 읽기가 그래프를 읽는 문장. 그래프는 눌러야 값을 보이므로, 화면 읽기에는 기간의 처음과 마지막 기록을 알려 준다 */
    fun chartSpoken(
        period: WeightPeriod,
        records: List<WeightRecord>,
    ): String {
        val head = "$TREND 그래프, 최근 ${periodLabel(period)}"
        val first = records.firstOrNull() ?: return "$head, 기록 없음"
        val last = records.last()
        if (records.size == 1) return "$head, 기록 1회, ${dateSpoken(first.date)} ${weightSpoken(first.weightKg)}"
        return "$head, 기록 ${records.size}회, ${dateSpoken(first.date)} ${weightSpoken(first.weightKg)}에서 " +
            "${dateSpoken(last.date)} ${weightSpoken(last.weightKg)}까지"
    }

    /** 화면 읽기가 고른 기록을 읽는 문장. `11월 10일 화요일, 62.4킬로그램` */
    fun recordSpoken(record: WeightRecord): String = "${dateSpoken(record.date)}, ${weightSpoken(record.weightKg)}"

    /** 그래프 왼쪽 끝의 날짜. `10월 12일`. 해가 다르면 `2025년 11월 11일` */
    fun dateShort(
        date: LocalDate,
        today: LocalDate = date,
    ): String =
        if (date.year ==
            today.year
        ) {
            "${date.monthValue}월 ${date.dayOfMonth}일"
        } else {
            "${date.year}년 ${date.monthValue}월 ${date.dayOfMonth}일"
        }

    /** 오늘 기록이 있을 때 조절기 위에 보이는 안내(Q-COACH-15). 예: `오늘 기록 67.6kg을 바꿔요` */
    fun replaceNotice(todayKg: BigDecimal): String = "오늘 기록 ${weightKg(todayKg)}을 바꿔요"

    fun inputError(error: WeightError): String =
        when (error) {
            WeightError.REQUIRED -> "체중을 입력해 주세요"
            WeightError.INVALID_FORMAT -> "숫자로 입력해 주세요"
            WeightError.OUT_OF_RANGE -> "20kg 이상 300kg 이하로 입력해 주세요"
            WeightError.TOO_MANY_DECIMALS -> "체중은 소수 첫째 자리까지 입력해 주세요"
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
