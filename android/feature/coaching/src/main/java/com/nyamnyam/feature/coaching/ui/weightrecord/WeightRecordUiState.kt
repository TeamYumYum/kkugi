package com.nyamnyam.feature.coaching.ui.weightrecord

import com.nyamnyam.feature.coaching.data.model.WeightRecord
import java.math.BigDecimal
import java.time.LocalDate

/** 최근 기록을 서버에서 읽은 상태. */
enum class WeightRecordStatus {
    LOADING,

    /** 처음 읽지 못했다. 목록 자리에 안내와 다시 시도 버튼을 둔다 */
    LOAD_FAILED,

    /** 읽었다 */
    LOADED,
}

/** 화면을 떠나야 하는 이유. 화면 회전에도 남도록 이벤트가 아니라 상태로 든다(마이 화면과 같다). */
enum class WeightRecordExit {
    LOGIN,
    ONBOARDING,
}

/** 그래프가 보여 주는 기간. [days]는 오늘을 포함한 일수다(S15P31E101-604). */
enum class WeightPeriod(
    val days: Long,
) {
    MONTH_1(30),
    MONTH_3(90),
    MONTH_6(180),
    YEAR_1(365),
}

/** 숫자를 눌러 직접 입력하는 중인 상태. [error]는 확정을 눌렀는데 규칙을 통과하지 못했을 때만 있다. */
data class WeightEditing(
    val text: String,
    val error: WeightError? = null,
)

/** 서버가 저장을 거절한 이유. 조절기 아래에 안내한다. */
enum class WeightSaveError {
    OUT_OF_RANGE,
    INVALID,

    /** 기기 시계가 서버보다 앞서 서버가 오늘을 미래로 봤다 */
    DATE_IN_FUTURE,
}

/**
 * [WeightRecordScreen]이 그리는 불변 상태.
 *
 * @property today 한국 시간 기준 오늘. 불러오기 전에는 null
 * @property records 최근 1년 기록, 날짜 내림차순
 * @property period 그래프가 보여 주는 기간
 * @property value 조절기의 값. 시작값은 오늘 기록 -> 최근 기록 -> 프로필 몸무게 순이고, 셋 다 없으면 null이라 기록할 수 없다
 * @property editing 숫자를 눌러 직접 입력하는 중이면 그 입력. null이면 조절기 모양이다
 * @property saveError 마지막 저장을 서버가 거절한 이유. 값을 바꾸면 지운다
 */
data class WeightRecordUiState(
    val status: WeightRecordStatus = WeightRecordStatus.LOADING,
    val today: LocalDate? = null,
    val records: List<WeightRecord> = emptyList(),
    val value: BigDecimal? = null,
    val editing: WeightEditing? = null,
    val period: WeightPeriod = WeightPeriod.MONTH_1,
    val saveError: WeightSaveError? = null,
    val isSaving: Boolean = false,
    val exit: WeightRecordExit? = null,
) {
    /** 오늘 기록. 있으면 "기록"이 그 값을 바꾼다(Q-COACH-15) */
    val todayRecord: WeightRecord? get() = today?.let { date -> records.firstOrNull { it.date == date } }

    /** 그래프에 그릴 기록. 고른 기간 안의 기록을 날짜 오름차순으로 준다. 오늘을 모르면 비어 있다 */
    val chartRecords: List<WeightRecord>
        get() {
            val end = today ?: return emptyList()
            val start = end.minusDays(period.days - 1)
            return records.filter { it.date in start..end }.sortedBy(WeightRecord::date)
        }

    val canDecrease: Boolean get() = value?.let(WeightInput::canDecrease) == true && !isSaving

    val canIncrease: Boolean get() = value?.let(WeightInput::canIncrease) == true && !isSaving

    val canSave: Boolean get() = value != null && !isSaving && exit == null
}

/** 화면이 한 번만 처리하는 일. [WeightRecordViewModel.events]로 나간다. */
sealed interface WeightRecordEvent {
    /** 저장했다. [created]면 "기록했어요", 아니면 "바꿨어요" */
    data class Saved(
        val created: Boolean,
    ) : WeightRecordEvent

    /** 연결 실패로 저장하지 못했다. 입력은 그대로다 */
    data object SaveNetworkFailed : WeightRecordEvent

    /** 그 밖의 이유로 저장하지 못했다 */
    data object SaveFailed : WeightRecordEvent
}
