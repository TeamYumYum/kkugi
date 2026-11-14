package com.nyamnyam.feature.home.ui.home

import com.nyamnyam.feature.home.data.model.LastMealStatus
import com.nyamnyam.feature.home.data.model.TodayCalorie
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 홈 문구. 값에 따라 달라지는 문장과 화면 낭독 문구를 한곳에 모아 단위 테스트한다. 모든 문구는 해요체다.
 * 스트릭 값은 화면 설계 `home`·`home-new`의 스트릭 타일을 따른다(0은 "오늘 시작", "이번 주 시작", REQ-GROWTH-01).
 * 칼로리 문구는 화면 설계 `home`의 `hm-hero`·`kcalBlock`과 `home-new`를 따른다(REQ-HOME-03, 플랜 S15P31E101-208).
 */
internal object HomeTexts {
    /** 상단 줄 꾸기 그림 단추. 마이를 연다(S15P31E101-654) */
    const val MY_BUTTON: String = "마이"

    const val LAST_MEAL_TITLE = "오늘의 마지막 끼니"
    const val LAST_MEAL_GOAL_MET = "오늘 목표 칼로리 채움"
    const val LAST_MEAL_UNAVAILABLE = "마지막 끼니 추천을 만들지 못했어요"

    fun lastMealMessage(status: LastMealStatus): String =
        when (status) {
            LastMealStatus.GOAL_MET -> LAST_MEAL_GOAL_MET
            LastMealStatus.UNAVAILABLE -> LAST_MEAL_UNAVAILABLE
            else -> LAST_MEAL_TITLE
        }

    /** 앱바 로고 */
    const val LOGO = "꾸기"

    /** 꾸기 그림의 대체 텍스트(규격 7.5) */
    const val KKUGI_DESCRIPTION = "꾸기"

    /** 꾸기 영역 제목. 오늘 칼로리가 없거나 목표가 준비되지 않았을 때 쓴다([heroTitle]) */
    const val HERO_TITLE = "오늘 먹은 식사를\n찍어 볼까요?"

    /** 꾸기 영역 설명 */
    const val HERO_SUBTITLE = "기록이 이어질수록 꾸기가 든든해져요"

    const val CAPTURE = "식사 사진 찍기"

    /** 오프라인에서 촬영 버튼을 눌렀을 때 알리는 이유(ADR-0023, REQ-HOME-06) */
    const val CAPTURE_OFFLINE_REASON = "인터넷에 연결되면 기록할 수 있어요"

    /** 비활성 모양 촬영 버튼의 상태 낭독 */
    const val CAPTURE_UNAVAILABLE_STATE = "사용할 수 없음, 인터넷 연결 필요"

    const val DIET_STREAK_LABEL = "식단 스트릭"
    const val WORKOUT_STREAK_LABEL = "운동 스트릭"

    const val CALORIE_TITLE = "오늘 칼로리"

    const val CALORIE_EATEN = "먹었어요"
    const val CALORIE_REMAINING = "남았어요"

    /** 프로필이 바뀐 뒤 칼로리 카드의 안내(REQ-COACH-17, S15P31E101-577) */
    const val RECALC_PENDING = "프로필이 바뀌었어요. 목표를 다시 계산할지 골라 주세요"

    /** 목표보다 더 먹었을 때 남은 칼로리 자리의 이름. 음수 대신 넘은 만큼을 보인다(D2) */
    const val CALORIE_OVER = "더 먹었어요"

    /** 목표가 아직 준비되지 않았을 때의 배지(D5, 화면 설계 `home-new`) */
    const val CALORIE_CALCULATING = "계산 중"

    /** 목표가 아직 없을 때 값 자리 */
    const val CALORIE_NO_VALUE = "—"

    const val GOAL_CALCULATING = "목표 계산 중"

    /** 목표가 아직 없을 때의 안내. 당겨서 새로고침으로 다시 읽는다(D5) */
    const val CALORIE_PREPARING_NOTICE = "입력한 목표와 신체 정보로 하루 목표를 만들고 있어요. 화면을 당기면 다시 확인해요."

    /** 꾸기 영역 설명(목표 준비 전). 화면 설계 `home-new` */
    const val HERO_SUBTITLE_PREPARING = "꾸기가 하루 목표를 계산하고 있어요"

    /** 처음 칼로리 불러오기가 오류(오프라인 아님)로 끝났을 때 */
    const val CALORIE_LOAD_FAILED = "오늘 칼로리를 불러오지 못했어요"

    /** 처음부터 연결이 없어 오늘 칼로리가 없을 때 */
    const val CALORIE_NO_CONNECTION = "연결되면 오늘 칼로리를 불러올게요"

    const val CALORIE_LOADING_DESCRIPTION = "오늘 칼로리를 불러오는 중이에요"

    const val OFFLINE_TITLE = "인터넷 연결이 없어요"

    /** 처음부터 연결이 없어 보여 줄 값이 없을 때의 배너 설명 */
    const val NO_CONNECTION = "연결되면 스트릭과 칼로리를 불러올게요. 식사 기록도 연결된 뒤에 할 수 있어요."

    /** 다시 불러오다 오류(오프라인 아님)가 났을 때 */
    const val REFRESH_FAILED = "최신 기록을 불러오지 못해 이전 값을 보여 드려요."

    /** 처음 불러오기가 오류(오프라인 아님)로 끝났을 때 */
    const val LOAD_FAILED = "스트릭을 불러오지 못했어요"

    const val RETRY = "다시 시도"

    /** 화면 낭독기의 새로고침 동작 이름. 당겨서 새로고침을 쓰기 어려운 사용자를 위한 수단이다(리뷰 U4) */
    const val REFRESH_ACTION = "새로고침"

    const val LOADING_DESCRIPTION = "스트릭을 불러오는 중이에요"

    /** 디버그 빌드에서 로고를 길게 누르면 여는 개발 메뉴의 낭독 이름(D10) */
    const val DEV_MENU = "개발 메뉴 열기"

    /** 상단 줄 종 아이콘의 낭독(S15P31E101-615 D4). 안 읽은 알림이 있으면 덧붙인다 */
    fun notificationBell(hasUnread: Boolean): String = if (hasUnread) "알림, 안 읽은 알림 있음" else "알림"

    /** 식단 스트릭 값. 0일이면 "오늘 시작"이다. */
    fun dietStreakValue(days: Int): String = if (days > 0) "${days}일째" else "오늘 시작"

    /** 운동 스트릭 값. 0주이면 "이번 주 시작"이다. 식단과 합치지 않는다(REQ-HOME-02). */
    fun workoutStreakValue(weeks: Int): String = if (weeks > 0) "${weeks}주째" else "이번 주 시작"

    /** 스트릭 타일의 낭독 문구. 예: "식단 스트릭 7일째" */
    fun streakDescription(
        label: String,
        value: String,
    ): String = "$label $value"

    /** 오프라인 기준 시각 표시. 기기 시간대와 상관없이 한국 시간이다(REQ-NF-06). 예: "12:05 기준" */
    fun offlineStamp(loadedAt: Instant): String = "${TIME.format(loadedAt.atZone(KOREA))} 기준"

    /**
     * 오프라인 배너 설명. 마지막 값이 있으면 그 기준 시각을, 없으면 연결 없음 안내를 쓴다(REQ-HOME-06).
     * 화면 설계 `home-offline`의 "사진을 보관했다가 저장" 문구는 ADR-0023과 어긋나 쓰지 않는다(-210에서 화면 설계를 고친다).
     */
    fun offlineBanner(loadedAt: Instant?): String =
        if (loadedAt != null) {
            "${offlineStamp(loadedAt)} 정보예요. 식사 기록은 연결된 뒤에 할 수 있어요."
        } else {
            NO_CONNECTION
        }

    /** 천 단위 쉼표를 넣은 kcal 숫자. 예: 2100 -> "2,100"(D6) */
    fun kcal(value: Int): String = NUMBER.format(value)

    /**
     * 꾸기 영역 제목. 목표가 준비되었으면 남은 칼로리 문장이고(화면 설계 `hm-hero`), 목표보다 더 먹었으면 넘은 만큼을 보인다(D2).
     * 오늘 칼로리가 없거나 목표가 준비되지 않았으면 기본 제목이다.
     */
    fun heroTitle(calorie: TodayCalorie?): String {
        val remaining = calorie?.remainingKcal
        return when {
            calorie == null || !calorie.goalReady || remaining == null -> HERO_TITLE
            remaining >= 0 -> "오늘 ${kcal(remaining)}kcal\n더 먹을 수 있어요"
            else -> "오늘 ${kcal(-remaining)}kcal\n더 먹었어요"
        }
    }

    /** 꾸기 영역 설명. 목표가 준비되었으면 "목표 2,100kcal 중 1,280kcal 먹었어요"다 */
    fun heroSubtitle(calorie: TodayCalorie?): String {
        val target = calorie?.targetKcal
        return when {
            calorie == null -> HERO_SUBTITLE
            !calorie.goalReady || target == null -> HERO_SUBTITLE_PREPARING
            else -> "목표 ${kcal(target)}kcal 중 ${kcal(calorie.intakeKcal)}kcal 먹었어요"
        }
    }

    /** 화면 문장의 낭독 문구. 화면 낭독기가 "kcal"를 단위로 읽게 바꾸고 줄바꿈을 띄어쓰기로 바꾼다 */
    fun spoken(text: String): String = text.replace("kcal", "킬로칼로리").replace("\n", " ")

    /** 남은 칼로리 자리의 이름. 목표보다 더 먹었으면 [CALORIE_OVER]다(D2) */
    fun remainingLabel(remainingKcal: Int?): String = if (remainingKcal != null && remainingKcal < 0) CALORIE_OVER else CALORIE_REMAINING

    /** 남은 칼로리 자리의 값. 목표가 없으면 [CALORIE_NO_VALUE], 음수면 넘은 만큼의 절댓값이다(D2) */
    fun remainingValue(remainingKcal: Int?): String = if (remainingKcal == null) CALORIE_NO_VALUE else kcal(kotlin.math.abs(remainingKcal))

    /**
     * 칼로리 카드를 TalkBack이 한 문장으로 읽는 설명. 카드를 누르면 목표 칼로리 화면이 열린다(S15P31E101-500).
     * 예: `칼로리, 400 kcal 남았어요, 목표 1,600 kcal 중 1,200 kcal 섭취, 목표 칼로리 근거 보기`
     */
    fun calorieCardDescription(
        calorie: TodayCalorie,
        recalcPending: Boolean = false,
    ): String =
        listOfNotNull(
            "칼로리",
            RECALC_PENDING.takeIf { recalcPending },
            "${remainingValue(calorie.remainingKcal)} kcal ${remainingLabel(calorie.remainingKcal)}",
            calorie.targetKcal?.let { "목표 ${kcal(it)} kcal 중 ${kcal(calorie.intakeKcal)} kcal 섭취" },
            "목표 칼로리 근거 보기",
        ).joinToString(", ")

    /** 진행 막대 아래 오른쪽 문구. 예: "목표 2,100kcal" */
    fun goalLabel(targetKcal: Int?): String = if (targetKcal == null) GOAL_CALCULATING else "목표 ${kcal(targetKcal)}kcal"

    /** 진행 막대 비율. 섭취 ÷ 목표를 0~1로 자른다. 목표가 없거나 0 이하이면 0이다 */
    fun calorieProgress(calorie: TodayCalorie): Float {
        val target = calorie.targetKcal ?: return 0f
        if (target <= 0) return 0f
        return (calorie.intakeKcal.toFloat() / target).coerceIn(0f, 1f)
    }

    /** 칼로리 구역 전체의 낭독 문구. 숫자 칸과 막대를 따로 읽지 않고 한 문장으로 읽는다 */
    fun calorieDescription(calorie: TodayCalorie): String {
        val eaten = "${kcal(calorie.intakeKcal)}킬로칼로리"
        val target = calorie.targetKcal
        val remaining = calorie.remainingKcal
        return when {
            !calorie.goalReady || target == null || remaining == null -> "$CALORIE_TITLE, $eaten 먹었어요. 하루 목표를 계산하고 있어요"
            remaining >= 0 -> "$CALORIE_TITLE, $eaten 먹었고 ${kcal(remaining)}킬로칼로리 남았어요. 목표 ${kcal(target)}킬로칼로리"
            else -> "$CALORIE_TITLE, $eaten 먹었고 목표보다 ${kcal(-remaining)}킬로칼로리 더 먹었어요. 목표 ${kcal(target)}킬로칼로리"
        }
    }

    // ───── 시안 G 홈(H1·E1, S15P31E101-601) ─────

    const val NO_BADGE = "아직 받은 뱃지가 없어요"
    const val SLEEPING_KKUGI = "잠든 꾸기"
    const val WALKING_KKUGI = "걷는 꾸기"
    const val PARTIAL_ERROR = "일부 기록을 불러오지 못했어요. 확인한 내용만 보여 드려요."

    /**
     * 상단 줄의 식단 스트릭. 예: "12일 연속". 0일이면 "오늘 시작"이다.
     *
     * <p>같은 홈 화면의 요약 시트가 [dietDays]로 "12일 연속"을 쓰는데 여기만 "12일차"여서 두 표현이 갈렸다.
     * 사용성 평가에서 둘을 헷갈린다고 해 "N일 연속" 하나로 맞췄다(화면 설계 2판 H3′, S15P31E101-654).
     */
    fun streakDay(days: Int): String = if (days > 0) dietDays(days) else "오늘 시작"

    /** 상단 줄의 낭독 문구 */
    fun streakRowDescription(
        days: Int,
        weeks: Int,
    ): String = "식단 스트릭 ${dietStreakValue(days)}, 운동 스트릭 ${workoutStreakValue(weeks)}, 스트릭 보기"

    /** 상단 식단 칩. 0일이면 "0일"이다 */
    fun chipDays(days: Int): String = "${days}일"

    /** 상단 운동 칩. 운동 스트릭은 주 단위로 센다 */
    fun chipWeeks(weeks: Int): String = "${weeks}주"

    fun dietDays(days: Int): String = "${days}일 연속"

    fun workoutWeeks(weeks: Int): String = "${weeks}주 연속"

    fun workoutThisWeek(
        counted: Int,
        target: Int,
    ): String = "$counted / ${target}회 이번 주"

    fun badgeEarned(name: String): String = "$name 뱃지를 받았어요"

    fun badgeCount(count: Int): String = if (count > 0) "받은 뱃지 ${count}개" else NO_BADGE

    /** 뱃지를 받은 날. 0일 전은 "오늘", 1일 전은 "어제"다 */
    fun daysAgo(days: Long): String =
        when (days) {
            0L -> "오늘"
            1L -> "어제"
            else -> "${days}일 전"
        }

    /** E1 배너. 마지막 값이 있으면 그 시각(한국 시간)을, 없으면 연결 뒤에 불러온다고 알린다 */
    fun offlineSceneBanner(loadedAt: Instant?): String =
        if (loadedAt != null) {
            "연결이 없어요. ${TIME.format(loadedAt.atZone(KOREA))}에 불러온 내용이에요"
        } else {
            "연결이 없어요. 연결되면 불러올게요"
        }

    // ───── E05 홈: 레일과 마지막 끼니 카드 ─────

    /** 레일의 대화 단추 글자와 낭독 */
    const val RAIL_CHAT = "대화"
    const val RAIL_CHAT_DESCRIPTION = "꾸기와 대화"

    /** 레일의 리포트 단추 글자 */
    const val RAIL_REPORT = "리포트"

    /** 레일의 리포트 단추 낭독. 리포트가 아직 없으면 그렇다고 덧붙이고, 안 읽은 리포트 알림이 있으면 알린다 */
    fun reportRailDescription(
        available: Boolean,
        unread: Boolean,
    ): String =
        when {
            !available -> "지난주 리포트, 아직 리포트가 없어요"
            unread -> "지난주 리포트, 새 리포트 있음"
            else -> "지난주 리포트"
        }

    const val LAST_MEAL_ICON = "🍽"
    const val LAST_MEAL_OPEN_HINT = "눌러서 보기"
    const val LAST_MEAL_EXPAND = "추천 펼치기"
    const val LAST_MEAL_COLLAPSE = "추천 접기"
    const val LAST_MEAL_PREVIOUS = "이전 추천"
    const val LAST_MEAL_NEXT = "다음 추천"
    const val LAST_MEAL_REFRESHING = "다른 조합을 찾고 있어요"
    const val LAST_MEAL_RECORD = "이대로 기록"

    /** 카드에 남은 시간. 한 시간 이상이면 "3:48 남음", 아니면 "45분 남음"이다(시안 `kd-tm`) */
    fun lastMealTimeLeft(minutes: Long): String =
        if (minutes >= 60) "${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')} 남음" else "${minutes}분 남음"

    /** [lastMealTimeLeft]의 낭독. "3:48"을 시각으로 읽지 않게 시간과 분으로 푼다 */
    fun lastMealTimeLeftSpoken(minutes: Long): String =
        when {
            minutes < 60 -> "${minutes}분 남음"
            minutes % 60 == 0L -> "${minutes / 60}시간 남음"
            else -> "${minutes / 60}시간 ${minutes % 60}분 남음"
        }

    /** 카드를 거둘 때까지 남은 분. 1분이 안 남아도 1분으로 올린다. 이미 지났으면 0이다 */
    fun lastMealMinutesLeft(
        expiresAt: Instant,
        now: Instant,
    ): Long {
        val seconds = Duration.between(now, expiresAt).seconds
        return if (seconds <= 0) 0 else (seconds + 59) / 60
    }

    /** 접힌 카드의 음식 줄. 음식 이름을 " + "로 잇는다. 길면 화면이 말줄임한다 */
    fun lastMealFoodsLine(names: List<String>): String = names.joinToString(" + ")

    /** 접힌 카드의 둘째 줄. 예: "560kcal · 눌러서 보기" */
    fun lastMealCollapsedDetail(kcal: BigDecimal): String = "${whole(kcal)}kcal · $LAST_MEAL_OPEN_HINT"

    /** 권장 양. 개수로 말할 수 있으면 "2개", 아니면 "400g"이다 */
    fun lastMealAmount(
        grams: Int,
        count: Int?,
    ): String = if (count != null && count > 0) "${count}개" else "${grams}g"

    /** 음식 행의 탄단지. 예: "탄 62 · 단 30 · 지 18"(g, 반올림) */
    fun lastMealMacros(
        carbohydrateG: BigDecimal,
        proteinG: BigDecimal,
        fatG: BigDecimal,
    ): String = "탄 ${whole(carbohydrateG)} · 단 ${whole(proteinG)} · 지 ${whole(fatG)}"

    /** 열량과 g을 정수로 반올림해 천 단위 쉼표를 넣는다 */
    fun whole(value: BigDecimal): String = kcal(value.setScale(0, RoundingMode.HALF_UP).toInt())

    /** 펼친 카드 아래 안내. 거두는 시각을 한국 시간으로 보인다. 예: "오후 9:12까지 보여요 · 저녁을 기록하면 사라져요" */
    fun lastMealExpiryNote(expiresAt: Instant): String = "${CLOCK.format(expiresAt.atZone(KOREA))}까지 보여요 · 저녁을 기록하면 사라져요"

    /** 장 표시. 예: "1/3" */
    fun lastMealPage(
        number: Int,
        count: Int,
    ): String = "$number/$count"

    /** 장 표시의 낭독. 예: "추천 3개 중 1번째" */
    fun lastMealPageSpoken(
        number: Int,
        count: Int,
    ): String = "추천 ${count}개 중 ${number}번째"

    /** 다시 추천 단추의 낭독. 남은 횟수를 함께 읽는다 */
    fun lastMealRefreshDescription(remaining: Int): String = "다시 추천, ${remaining}번 남음"

    /** 접힌 카드 전체의 낭독. 예: "오늘의 마지막 끼니, 3시간 48분 남음, 연어 포케, 560킬로칼로리" */
    fun lastMealCardDescription(
        minutesLeft: Long,
        names: List<String>,
        kcal: BigDecimal,
    ): String = "$LAST_MEAL_TITLE, ${lastMealTimeLeftSpoken(minutesLeft)}, ${names.joinToString(", ")}, ${whole(kcal)}킬로칼로리"

    /** 펼친 카드 음식 행의 낭독. 예: "연어 포케 400g, 560킬로칼로리, 탄수화물 62g, 단백질 30g, 지방 18g" */
    fun lastMealFoodDescription(
        name: String,
        amount: String,
        kcal: BigDecimal,
        carbohydrateG: BigDecimal,
        proteinG: BigDecimal,
        fatG: BigDecimal,
    ): String = "$name $amount, ${whole(kcal)}킬로칼로리, 탄수화물 ${whole(carbohydrateG)}g, 단백질 ${whole(proteinG)}g, 지방 ${whole(fatG)}g"

    private val NUMBER: NumberFormat = NumberFormat.getIntegerInstance(Locale.KOREA)

    private val KOREA: ZoneId = ZoneId.of("Asia/Seoul")
    private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    /** "오후 9:12" */
    private val CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("a h:mm", Locale.KOREA)
}
