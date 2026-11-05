package com.nyamnyam.feature.coaching.data

import com.nyamnyam.core.auth.CurrentMemberProvider
import com.nyamnyam.feature.coaching.data.model.HealthGoal
import com.nyamnyam.feature.coaching.data.model.WeeklyReportLoad
import kotlinx.coroutines.CancellationException
import java.time.LocalDate
import javax.inject.Inject

/**
 * [WeeklyReportSource]로 리포트를 읽고, [WeeklyReportSeenStore]에 지금 회원 기준으로 열어 본 주를 기억한다(플랜 S15P31E101-461 D4·D7).
 * 회원 ID를 읽지 못하면 기억이 없는 것으로 본다. 카드가 한 번 더 보여도 회원이 잃는 것이 없기 때문이다.
 */
class DefaultWeeklyReportRepository
    @Inject
    constructor(
        private val source: WeeklyReportSource,
        private val seenStore: WeeklyReportSeenStore,
        private val currentMember: CurrentMemberProvider,
        private val healthGoals: HealthGoalSource,
    ) : WeeklyReportRepository {
        override suspend fun latest(): WeeklyReportLoad = source.latest()

        override suspend fun ofWeek(weekStartDate: LocalDate): WeeklyReportLoad = source.ofWeek(weekStartDate)

        override suspend fun lastOpenedWeek(): LocalDate? = seenStore.read(memberIdOrNull())

        /**
         * 기억한 주보다 늦은 주일 때만 덮어쓴다(리뷰 W1). 지난 알림으로 이전 리포트를 열어도 이미 본 최신 리포트의 카드가 다시 나타나지 않게 하기 위해서다.
         */
        override suspend fun rememberOpened(weekStartDate: LocalDate) {
            val memberId = memberIdOrNull() ?: return
            val remembered = seenStore.read(memberId)
            if (remembered != null && !weekStartDate.isAfter(remembered)) return
            seenStore.remember(memberId, weekStartDate)
        }

        override suspend fun healthGoal(): HealthGoal? = healthGoals.current()

        private suspend fun memberIdOrNull(): Long? =
            try {
                currentMember.currentMemberId()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
    }
