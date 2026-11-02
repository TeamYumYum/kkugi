package com.nyamnyam.feature.home.data.model

import java.time.Instant
import java.time.LocalDate

/**
 * 폰 홈 화면 위젯이 마지막으로 받은 표시값(REQ-HOME-07, ADR-0032 결정 2). 앱 홈과 같은 두 조회([HomeStreaks], [TodayCalorie])를
 * 한 번에 받은 결과다. 위젯은 앱 프로세스가 없을 때도 그려야 하므로 이 값만 기기에 둔다. 식사 기록이나 사진은 담지 않는다(ADR-0023).
 *
 * @property memberId 이 값을 받은 회원 ID. 지금 로그인한 회원과 다르면 쓰지 않는다. 정리기가 지우지 못했을 때를 막는다
 * @property date 칼로리 값의 한국 시간 날짜. 오늘이 아니면 칼로리를 보이지 않는다(설계 결정 D8)
 * @property goalReady 그날 목표가 준비되었는지
 * @property targetKcal 목표 칼로리. [goalReady]가 false면 null이다
 * @property intakeKcal 섭취 칼로리
 * @property dietDays 식단 스트릭 일수
 * @property workoutWeeks 운동 스트릭 주수
 * @property loadedAt 서버에서 받은 시각. 오래된 값을 보일 때 "HH:mm 기준"에 쓴다
 */
data class HomeWidgetSnapshot(
    val memberId: Long,
    val date: LocalDate,
    val goalReady: Boolean,
    val targetKcal: Int?,
    val intakeKcal: Int,
    val dietDays: Int,
    val workoutWeeks: Int,
    val loadedAt: Instant,
)
