package com.nyamnyam.feature.home.ui.home

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 홈 문구. 값에 따라 달라지는 문장과 화면 낭독 문구를 한곳에 모아 단위 테스트한다. 모든 문구는 해요체다.
 * 스트릭 값은 화면 설계 `home`·`home-new`의 스트릭 타일을 따른다(0은 "오늘 시작", "이번 주 시작", REQ-GROWTH-01).
 */
internal object HomeTexts {
    /** 앱바 로고 */
    const val LOGO = "꾸기"

    /** 꾸기 그림의 대체 텍스트(규격 7.5) */
    const val KKUGI_DESCRIPTION = "꾸기"

    /** 꾸기 영역 제목. 오늘 칼로리 요약(-208)이 들어오면 남은 칼로리 문장으로 바뀐다 */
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

    /** 오늘 칼로리 값 자리표시. 오늘 칼로리 요약(-208)이 실제 값으로 바꾼다(D7) */
    const val CALORIE_PLACEHOLDER = "—"

    /** 칼로리 자리표시의 낭독 문구. 온보딩 직후의 "목표 계산 중"과 헷갈리지 않게 다르게 쓴다(D7) */
    const val CALORIE_PLACEHOLDER_DESCRIPTION = "오늘 칼로리 요약은 준비 중이에요"

    const val OFFLINE_TITLE = "인터넷 연결이 없어요"

    /** 처음부터 연결이 없어 보여 줄 값이 없을 때의 배너 설명 */
    const val NO_CONNECTION = "연결되면 스트릭을 불러올게요. 식사 기록도 연결된 뒤에 할 수 있어요."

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

    private val KOREA: ZoneId = ZoneId.of("Asia/Seoul")
    private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
}
