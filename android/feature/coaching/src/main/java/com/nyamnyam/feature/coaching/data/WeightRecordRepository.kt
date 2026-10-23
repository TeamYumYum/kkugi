package com.nyamnyam.feature.coaching.data

import com.nyamnyam.feature.coaching.data.model.WeightRecordsLoad
import com.nyamnyam.feature.coaching.data.model.WeightSaveResult
import java.math.BigDecimal

/**
 * 체중 기록 화면이 의존하는 유일한 데이터 창구(ADR-04, 규칙 viewmodel-repository-only).
 * 원격(:core의 Retrofit 서비스)과 DTO ↔ 모델 매핑은 구현([DefaultWeightRecordRepository])에 숨긴다. 실패는 예외가 아니라 결과 타입으로 돌려준다.
 */
interface WeightRecordRepository {
    /** 최근 30일 기록과, 기록이 없을 때 쓸 프로필 몸무게를 불러온다. */
    suspend fun load(): WeightRecordsLoad

    /** 오늘(한국 날짜) 체중을 기록한다. 오늘 기록이 있으면 바뀐다(Q-COACH-15). 값은 그대로 보내고 반올림은 서버가 한다. */
    suspend fun recordToday(weightKg: BigDecimal): WeightSaveResult
}
