package com.nyamnyam.core.push

import com.nyamnyam.core.auth.CurrentMemberProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 받은 알림 표시(플랜 S15P31E101-363 T10-T13). 로그인한 회원 대상만 알림 키를 tag로 게시한다. */
class PushMessagePresenterTest {
    private val poster = RecordingPoster()

    private fun presenter(current: Long?) =
        PushMessagePresenter(
            object : CurrentMemberProvider {
                override suspend fun currentMemberId(): Long? = current
            },
            poster,
        )

    private fun message(
        memberId: String? = "7",
        key: String? = "MEAL_REMINDER:2026-10-31",
    ): Map<String, String> =
        buildMap {
            memberId?.let { put("memberId", it) }
            key?.let { put("key", it) }
            put("title", "오늘 식사를 기록해 주세요")
            put("body", "아직 기록한 식사가 없어요")
        }

    @Test
    fun lastMealCarriesHomeDestination() =
        runTest {
            val presenter = presenter(current = 7)
            presenter.present(message() + ("type" to "LAST_MEAL"))
            presenter.present(message() + ("type" to "OTHER"))
            presenter.present(message())
            assertEquals(listOf(PushDestination.HOME, null, null), poster.posted.map { it.destination })
            assertEquals(List(3) { "MEAL_REMINDER:2026-10-31" }, poster.posted.map { it.key })
        }

    /** T10 */
    @Test
    fun postsSignedInMembersMessageWithKeyAsTag() =
        runTest {
            presenter(current = 7).present(message())

            assertEquals(listOf(Posted("MEAL_REMINDER:2026-10-31", "오늘 식사를 기록해 주세요", "아직 기록한 식사가 없어요")), poster.posted)
        }

    /** T11 */
    @Test
    fun ignoresOtherMembersMessage() =
        runTest {
            presenter(current = 7).present(message(memberId = "8"))

            assertTrue(poster.posted.isEmpty())
        }

    /** T12 */
    @Test
    fun ignoresWhenSignedOut() =
        runTest {
            presenter(current = null).present(message())

            assertTrue(poster.posted.isEmpty())
        }

    /** T13 */
    @Test
    fun dropsMissingOrInvalidFields() =
        runTest {
            val presenter = presenter(current = 7)

            presenter.present(message(memberId = null))
            presenter.present(message(memberId = "칠"))
            presenter.present(message(key = null))
            presenter.present(message(key = " "))
            presenter.present(emptyMap())

            assertTrue(poster.posted.isEmpty())
        }

    /** 리뷰 W4. 제목이 없거나 비면 표시할 수 없으므로 버린다 */
    @Test
    fun dropsMissingOrBlankTitle() =
        runTest {
            val presenter = presenter(current = 7)

            presenter.present(message() - "title")
            presenter.present(message() + ("title" to " "))

            assertTrue(poster.posted.isEmpty())
        }

    /** 플랜 S15P31E101-461 T12. 예약 필드를 뺀 나머지 데이터를 extras로 넘긴다(설계 결정 D9) */
    @Test
    fun passesExtras() =
        runTest {
            presenter(current = 7).present(
                message(key = "WEEKLY_REPORT:2026-11-09") + ("weekStartDate" to "2026-11-09"),
            )

            assertEquals(listOf(mapOf("weekStartDate" to "2026-11-09")), poster.extras)
        }

    /** 플랜 S15P31E101-461 T13. extras가 있어도 다른 회원의 알림은 게시하지 않는다(기존 규칙 유지) */
    @Test
    fun otherMember_notPosted() =
        runTest {
            presenter(current = 7).present(message(memberId = "8") + ("weekStartDate" to "2026-11-09"))

            assertTrue(poster.posted.isEmpty())
            assertTrue(poster.extras.isEmpty())
        }

    private data class Posted(
        val key: String,
        val title: String,
        val body: String,
        val destination: PushDestination? = null,
    )

    private class RecordingPoster : PushNotificationPoster {
        val posted = mutableListOf<Posted>()
        val extras = mutableListOf<Map<String, String>>()

        override fun post(
            key: String,
            title: String,
            body: String,
            destination: PushDestination?,
            extras: Map<String, String>,
        ) {
            posted += Posted(key, title, body, destination)
            this.extras += extras
        }
    }
}
