package com.nyamnyam.feature.coaching.data

import com.nyamnyam.feature.coaching.data.model.RecalcResult
import com.nyamnyam.feature.coaching.data.model.TargetCalorieLoad
import com.nyamnyam.feature.coaching.data.model.TargetChangeResult

/**
 * 목표 칼로리 화면이 의존하는 유일한 데이터 창구(ADR-04, 규칙 viewmodel-repository-only). 실패는 예외가 아니라 결과 타입으로 돌려준다.
 * 홈은 읽기 전용이라(ADR-0028) 목표 칼로리 쓰기는 이 Coaching 화면이 맡는다(S15P31E101-500).
 */
interface TargetCalorieRepository {
    /** 지금 계획과 조정 근거를 읽는다. */
    suspend fun load(): TargetCalorieLoad

    /** 목표를 직접 고친다. 새 값은 내일 하루 목표부터 적용된다. */
    suspend fun changeTarget(targetKcal: Int): TargetChangeResult

    /** 주간 재조정과 같은 방법으로 다시 계산한다. 오늘 하루 목표도 바뀐다. */
    suspend fun recalculate(): RecalcResult

    /** 재계산 안내에서 "그대로 두기"를 골랐다. 목표는 그대로이고 안내만 닫힌다(REQ-COACH-17, S15P31E101-577). */
    suspend fun dismissRecalc(): RecalcResult
}
