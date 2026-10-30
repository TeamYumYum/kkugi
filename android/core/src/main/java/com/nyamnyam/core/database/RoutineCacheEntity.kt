package com.nyamnyam.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 서버 루틴의 폰 읽기 사본 한 행(REQ-WORKOUT-02·09·20, D07·D32·D50). 명령을 받지 않으며 오프라인 시작 때 시작 구성의 원본이 된다.
 * 루틴 하나를 통째로 읽고 통째로 바꾸므로 종목·세트를 테이블로 나누지 않는다(플랜 S15P31E101-114 Q1).
 *
 * @property memberId 이 사본을 받은 회원 ID. 모든 조회는 현재 회원과 같은 행만 본다. 로그아웃 정리가 실패하거나 늦은 응답이 정리 뒤에
 *   도착해도 다른 회원에게 보이지 않게 한다(요구사항 2.9장, S15P31E101-393)
 * @property payload 계약 `RoutineResponse`를 `NetworkJson`으로 직렬화한 문자열. 종목 텍스트는 없고 exerciseId로 카탈로그 사본과 결합한다
 */
@Entity(tableName = "routine_cache", indices = [Index("memberId")])
data class RoutineCacheEntity(
    @PrimaryKey val id: Long,
    val memberId: Long,
    val payload: String,
)
