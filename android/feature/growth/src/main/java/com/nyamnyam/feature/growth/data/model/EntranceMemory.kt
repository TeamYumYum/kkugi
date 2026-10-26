package com.nyamnyam.feature.growth.data.model

import java.time.LocalDate

/**
 * 성장 탭에 들어올 때의 연출(걷기, 주간 운동 축하 컷신)을 정하려고 기기에 기억해 두는 값(플랜 S15P31E101-253 설계 결정 15~17).
 *
 * @property lastSeenOn 마지막으로 성장 탭 블럭 길을 본 날(한국 시간). 처음이면 null이다
 * @property celebratedWeek 주간 운동 축하 컷신을 마지막으로 본 주의 시작 월요일. 본 적이 없으면 null이다
 */
data class EntranceMemory(
    val lastSeenOn: LocalDate?,
    val celebratedWeek: LocalDate?,
)
