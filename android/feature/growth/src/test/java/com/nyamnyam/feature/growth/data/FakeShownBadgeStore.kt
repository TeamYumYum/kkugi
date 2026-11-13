package com.nyamnyam.feature.growth.data

import com.nyamnyam.core.badge.ShownBadgeStore

/** [DefaultGrowthRepository] 테스트용 "보여 준 뱃지" 기록 대역. 메모리에만 둔다. 회원을 가르는 동작은 :core 구현이 한다 */
class FakeShownBadgeStore(
    var codes: Set<String>? = null,
) : ShownBadgeStore {
    override suspend fun read(): Set<String>? = codes

    override suspend fun remember(codes: Set<String>) {
        this.codes = this.codes.orEmpty() + codes
    }

    override suspend fun rememberIfStarted(codes: Set<String>) {
        this.codes?.let { this.codes = it + codes }
    }
}
