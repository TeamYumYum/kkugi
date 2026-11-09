package com.nyamnyam.feature.growth.data.model

import java.time.LocalDate

/**
 * 성장 탭에 들어올 때의 연출(걷기, 주간 운동 축하 컷신, 새 소식)을 정하려고 기기에 기억해 두는 값
 * (플랜 S15P31E101-253 설계 결정 15~17, 플랜 S15P31E101-260 설계 결정 4).
 *
 * 식단과 운동 값은 나중에 더한 것이라 기본값이 null이다. 예전에 저장해 둔 값에는 이 키가 없어서, 그때는 "아직 본 적 없음"으로 본다.
 *
 * @property lastSeenOn 마지막으로 성장 탭 블럭 길을 본 날(한국 시간). 처음이면 null이다
 * @property celebratedWeek 주간 운동 축하 컷신을 마지막으로 본 주의 시작 월요일. 본 적이 없으면 null이다
 * @property lastSeenDietDays 마지막으로 본 식단 스트릭 일수. 이 값이 0보다 큰데 지금 0이면 "끊긴 날 위로" 소식을 띄운다
 * @property lastSeenDietLongestDays 마지막으로 본 식단 최고 기록 일수. 지금 값이 이보다 크면 "새 최고 기록" 소식을 띄운다
 * @property lastSeenWorkoutWeeks 마지막으로 본 운동 스트릭 주수다. 저장한 적이 없으면 null이다.
 * @property lastSeenWorkoutLongestWeeks 마지막으로 본 운동 최고 주수다. 소식 판단에만 쓴다.
 * @property shownBadgeCodes 획득 시트로 이미 띄워 준 뱃지 종류. 저장한 적이 없으면 null이고, 그때는 지금 받은 뱃지를
 * 모두 본 것으로 적고 띄우지 않는다. 기능을 켠 날 과거 뱃지를 몰아 띄우지 않기 위해서다(S15P31E101-301 설계 결정 3)
 */
data class EntranceMemory(
    val lastSeenOn: LocalDate?,
    val celebratedWeek: LocalDate?,
    val lastSeenDietDays: Int? = null,
    val lastSeenDietLongestDays: Int? = null,
    val shownBadgeCodes: Set<String>? = null,
    val lastSeenWorkoutWeeks: Int? = null,
    val lastSeenWorkoutLongestWeeks: Int? = null,
)
