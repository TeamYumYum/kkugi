package com.nyamnyam.feature.coaching.ui.targetcalorie

import com.nyamnyam.feature.coaching.data.model.HoldReason
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.abs

/** 목표 칼로리 화면 문구(S15P31E101-500). 모든 문구는 해요체다. 숫자에 따라 달라지는 문장은 여기서 만들어 단위 테스트한다. */
internal object TargetCalorieTexts {
    const val TITLE = "목표 칼로리"
    const val LOADING = "목표를 불러오는 중이에요"
    const val LOAD_FAILED = "목표를 불러오지 못했어요"
    const val RETRY = "다시 시도"
    const val BASIS = "이렇게 정했어요"
    const val NO_RECORDS_YET = "아직 기록이 쌓이지 않았어요. 기록이 쌓이면 목표를 맞춰요."
    const val GOAL_CHECK = "체중이 건강 범위의 끝에 가까워 유지 속도로 계산했어요. 건강 목표를 바꿀지 확인해 보세요."
    const val EDIT = "직접 정하기"
    const val INPUT_LABEL = "목표 칼로리"
    const val UNIT = "kcal"
    const val SAVE = "저장"
    const val SAVING = "저장하는 중"
    const val RECALC = "다시 계산"
    const val RECALCULATING = "계산하는 중"
    const val RECALC_HINT = "지난 2주 기록과 지금 프로필로 바로 다시 맞춰요. 오늘 목표부터 바뀌어요."

    /** 기록이 없으면 기본 공식으로 계산한다(REQ-COACH-17). 버튼이 왜 있는지 알리려고 기록이 없을 때만 쓴다(S15P31E101-702) */
    const val RECALC_HINT_NO_RECORDS = "기록이 없어서 지금 프로필의 기본 공식으로 계산해요. 오늘 목표부터 바뀌어요."
    const val RECALCULATED = "목표를 다시 계산했어요"
    const val RECALC_UNAVAILABLE = "지금은 다시 계산하지 못했어요. 잠시 후 다시 시도해 주세요"
    const val RECALC_CONFLICT = "그사이 목표가 바뀌었어요. 바뀐 목표를 확인해 주세요"
    const val NETWORK_FAILED = "연결을 확인해 주세요"
    const val FAILED = "저장하지 못했어요. 다시 시도해 주세요"
    const val EDIT_UNAVAILABLE = "지금은 목표를 직접 정할 수 없어요"
    const val RECALC_OVERRIDES_MANUAL = "직접 정한 목표도 새로 계산한 값으로 바뀌어요"
    const val RECALC_PENDING_TITLE = "프로필이 바뀌었어요"
    const val RECALC_PENDING_BODY = "바뀐 프로필로 목표를 다시 계산할까요? 그대로 두면 다음 조정부터 반영돼요."
    const val KEEP = "그대로 두기"
    const val RECALC_DISMISSED = "목표를 그대로 두었어요"
    const val RECALC_FAILED = "다시 계산하지 못했어요. 다시 시도해 주세요"
    const val RECALCULATED_RELOAD_FAILED = "다시 계산했어요. 새 목표는 화면을 다시 열면 보여요"
    const val APPLIES_FROM_TOMORROW = "오늘 목표는 그대로이고, 이 값은 내일부터 적용돼요"
    const val INPUT_EMPTY = "숫자를 입력해 주세요"

    /** 큰 숫자 위의 이름. 숫자만 있으면 무엇인지 알 수 없어서 둔다(S15P31E101-604 D1) */
    const val GOAL_LABEL = "하루 목표"
    const val AUTO_TAG = "자동"

    /**
     * 추천 목표가 추정 소모와 다른 이유. 속도와 변화폭 숫자는 서버가 주지 않으므로 쓰지 않는다(S15P31E101-626 D3).
     * 변화폭과 하한에 걸리면 감량 중에도 추천 목표가 추정 소모보다 많을 수 있다. 그래서 방향("맞춰 가요")과 두 제한을 함께 쓴다.
     */
    const val BASIS_NOTE =
        "목표는 한 주에 조금씩만 바뀌고, 건강을 위한 최저 기준 아래로는 내려가지 않아요."
    const val BASIS_INTAKE = "지난 2주 평균 섭취"
    const val BASIS_WEIGHT = "체중 변화"
    const val BASIS_TDEE = "하루 추정 소모"
    const val BASIS_RECOMMENDED = "추천 목표"
    const val CHANGE = "목표 바꾸기"
    const val RECALC_TITLE = "기록으로 다시 계산하기"

    /** 맨 위 안내가 다시 계산을 묻는 동안 "목표 바꾸기" 절에 남기는 안내. 카드가 없어진 것으로 읽지 않게 한다(S15P31E101-626 D6) */
    const val RECALC_ASKED_ABOVE = "프로필이 바뀌어 화면 맨 위에서 다시 계산할지 묻고 있어요"
    const val EDIT_HINT = "직접 정한 목표는 내일부터 적용되고, 자동으로 바뀌지 않아요."
    const val WEIGHT_LINK = "체중 기록하기"
    const val WEIGHT_LINK_HINT = "체중을 자주 기록할수록 목표가 정확해져요"

    private val number = NumberFormat.getIntegerInstance(Locale.KOREA)

    /**
     * 다음 자동 조정 날. 서버의 주간 재조정(REQ-COACH-14)을 화면에서는 "자동 조정"이라고만 부른다(S15P31E101-626 D5).
     * 재조정은 매주 월요일 0시 10분에 돈다. 월요일 당일에는 이미 돌았으므로 다음 주 월요일이다.
     * 예: `다음 자동 조정은 11월 16일 (월)이에요`
     */
    fun nextAdjustment(today: LocalDate): String {
        val next = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
        return "다음 자동 조정은 ${next.monthValue}월 ${next.dayOfMonth}일 (월)이에요"
    }

    /** 근거 표의 체중 변화 값. 예: `주 -0.14kg`, `거의 없음` */
    fun weightPerWeek(kgPerWeek: Double): String {
        val rounded = Math.round(kgPerWeek * 100) / 100.0
        if (abs(rounded) < 0.005) return "거의 없음"
        val sign = if (rounded > 0) "+" else "-"
        return "주 $sign${String.format(Locale.ROOT, "%.2f", abs(rounded))}kg"
    }

    /** 근거 표의 기록 일수. 예: `12일 기록` */
    fun loggedDays(days: Int): String = "${days}일 기록"

    /** `1,600 kcal` */
    fun kcal(value: Int): String = "${number.format(value)} kcal"

    /** 직접 정한 목표의 안내. 예: `직접 정한 목표예요. 추천 목표는 1,600 kcal예요` */
    fun manualNotice(recommendedKcal: Int?): String =
        if (recommendedKcal == null) "직접 정한 목표예요" else "직접 정한 목표예요. ${BASIS_RECOMMENDED}는 ${kcal(recommendedKcal)}예요"

    /**
     * 추천 목표가 하루 추정 소모와 얼마나 다른가. 화면에 함께 보이는 두 서버 값의 차이만 쓴다(S15P31E101-626 D1).
     * 차이에는 건강 목표 속도뿐 아니라 주당 변화폭과 하한도 들어 있어서 이유를 붙이지 않는다.
     * 예: `추정 소모보다 318 kcal 적어요`
     */
    fun gapFromTdee(
        recommendedKcal: Int,
        estimatedTdeeKcal: Int,
    ): String {
        val gap = recommendedKcal - estimatedTdeeKcal
        return when {
            gap < 0 -> "추정 소모보다 ${kcal(-gap)} 적어요"
            gap > 0 -> "추정 소모보다 ${kcal(gap)} 많아요"
            else -> "추정 소모와 같아요"
        }
    }

    /** 화면 읽기용 추천 목표 줄. 예: `추천 목표 1,488 kcal, 추정 소모보다 318 kcal 적어요` */
    fun recommended(
        recommendedKcal: Int,
        estimatedTdeeKcal: Int,
    ): String = "$BASIS_RECOMMENDED ${kcal(recommendedKcal)}, ${gapFromTdee(recommendedKcal, estimatedTdeeKcal)}"

    /**
     * 직접 정하기 범위가 왜 그 값인가. 범위는 추천 목표의 일정 비율 안이고 하한보다 낮지 않다(REQ-COACH-14).
     * 비율과 하한 숫자는 서버가 주지 않으므로 쓰지 않는다(S15P31E101-626 D4).
     */
    fun rangeReason(recommendedKcal: Int?): String {
        val basis = if (recommendedKcal == null) BASIS_RECOMMENDED else "$BASIS_RECOMMENDED ${kcal(recommendedKcal)}"
        return "범위는 ${basis}를 기준으로 정해져요."
    }

    /** 근거 줄. 값이 없는 줄은 만들지 않는다 */
    fun avgIntake(
        avgIntakeKcal: Int,
        loggedDays: Int?,
    ): String =
        if (loggedDays == null) {
            "지난 2주 평균 섭취 ${kcal(avgIntakeKcal)}"
        } else {
            "지난 2주 평균 섭취 ${kcal(avgIntakeKcal)} (${loggedDays}일 기록)"
        }

    /** 예: `체중 변화 주 -0.14kg`, `체중 변화 주 +0.20kg`, `체중 변화 거의 없음` */
    fun weightChange(kgPerWeek: Double): String {
        val rounded = Math.round(kgPerWeek * 100) / 100.0
        if (abs(rounded) < 0.005) return "체중 변화 거의 없음"
        val sign = if (rounded > 0) "+" else "-"
        return "체중 변화 주 $sign${String.format(Locale.ROOT, "%.2f", abs(rounded))}kg"
    }

    fun estimatedTdee(kcal: Int): String = "하루 추정 소모 ${kcal(kcal)}"

    fun holdReason(reason: HoldReason): String =
        when (reason) {
            HoldReason.NOT_ENOUGH_RECORDS -> "기록이 아직 적어서 이번에는 목표를 그대로 두었어요"
            HoldReason.IMPLAUSIBLE_RECORDS -> "체중 기록이 갑자기 크게 바뀌어서 이번에는 목표를 그대로 두었어요"
        }

    /** 예: `1,280~1,920 kcal 사이로 정할 수 있어요` */
    fun range(range: IntRange): String = "${number.format(range.first)}~${kcal(range.last)} 사이로 정할 수 있어요"

    /** 예: `내일부터 1,700 kcal가 적용돼요` */
    fun savedFromTomorrow(kcal: Int): String = "내일부터 ${kcal(kcal)}가 적용돼요"

    fun outOfRange(range: IntRange?): String = range?.let { "${number.format(it.first)}~${kcal(it.last)} 사이로 입력해 주세요" } ?: FAILED
}
