package com.nyamnyam.feature.coaching.data.model

import java.math.BigDecimal
import java.time.LocalDate

/** 하루 체중 기록 하나(REQ-COACH-10). 회원·날짜당 하나다(Q-COACH-15). */
data class WeightRecord(
    val date: LocalDate,
    val weightKg: BigDecimal,
)

/** 체중 화면을 처음 열 때 불러온 결과. */
sealed interface WeightRecordsLoad {
    /**
     * @property today 한국 시간 기준 오늘. 오늘 기록이 있는지 가리는 기준이다
     * @property records 최근 기록. 날짜 내림차순
     * @property fallbackWeightKg 기록이 하나도 없을 때 조절기의 시작값으로 쓸 프로필 몸무게. 기록이 있거나 프로필을 읽지 못하면 null
     */
    data class Loaded(
        val today: LocalDate,
        val records: List<WeightRecord>,
        val fallbackWeightKg: BigDecimal?,
    ) : WeightRecordsLoad

    /** 토큰이 통하지 않는다. 다시 로그인한다 */
    data object LoginRequired : WeightRecordsLoad

    /** 온보딩 전 회원이다. 온보딩으로 간다 */
    data object OnboardingRequired : WeightRecordsLoad

    /** 연결 실패 */
    data object Network : WeightRecordsLoad

    /** 그 밖의 서버 오류 */
    data object Failure : WeightRecordsLoad
}

/** 오늘 체중을 기록한 결과. */
sealed interface WeightSaveResult {
    /** @property created 새로 만들었으면 true, 오늘 기록을 바꿨으면 false */
    data class Saved(
        val record: WeightRecord,
        val created: Boolean,
    ) : WeightSaveResult

    /** 서버가 20~300kg 밖으로 거절했다. 폰이 먼저 막으므로 두 규칙이 어긋났을 때만 온다 */
    data object OutOfRange : WeightSaveResult

    /** 서버가 값 형식으로 거절했다 */
    data object Invalid : WeightSaveResult

    /** 서버가 오늘 날짜를 미래로 봤다. 기기 시계가 서버보다 앞설 때 온다. 값을 고쳐도 풀리지 않는다 */
    data object DateInFuture : WeightSaveResult

    data object LoginRequired : WeightSaveResult

    data object OnboardingRequired : WeightSaveResult

    data object Network : WeightSaveResult

    data object Failure : WeightSaveResult
}
