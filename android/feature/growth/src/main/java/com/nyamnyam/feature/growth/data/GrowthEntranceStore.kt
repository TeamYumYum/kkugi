package com.nyamnyam.feature.growth.data

import android.content.Context
import android.content.SharedPreferences
import com.nyamnyam.core.auth.MemberLocalDataCleaner
import com.nyamnyam.feature.growth.data.model.EntranceMemory
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeParseException
import javax.inject.Inject

/** [EntranceMemory]를 기기에 읽고 쓰는 곳. [DefaultGrowthRepository]만 쓴다(규칙 viewmodel-repository-only). */
interface GrowthEntranceStore {
    /**
     * 기억해 둔 값을 읽는다. 저장해 둔 주인이 [memberId]와 다르면 아무것도 기억하지 않은 것으로 본다.
     * 같은 기기에서 계정을 바꿨을 때 앞 회원의 기록이 뒤 회원에게 보이지 않게 하기 위해서다(리뷰 F1, Q-WORKOUT-27과 같은 방식).
     *
     * @param memberId 지금 로그인한 회원. 로그아웃 상태이면 null이고, 그때도 아무것도 기억하지 않은 것으로 본다
     */
    suspend fun read(memberId: Long?): EntranceMemory

    /**
     * 연출을 시작할 때 부른다. 그래서 도중에 화면을 떠나도 다시 재생하지 않는다(설계 결정 17).
     *
     * @param seenOn 오늘
     * @param celebratedWeek 이번에 축하 컷신을 띄우면 이번 주 월요일, 아니면 null. null이면 이전 값을 그대로 둔다
     * @param memberId 지금 로그인한 회원. 저장값의 주인으로 함께 적는다
     * @param dietDays 이번에 보여 준 식단 스트릭 일수
     * @param dietLongestDays 이번에 보여 준 식단 최고 기록 일수
     */
    suspend fun remember(
        memberId: Long?,
        seenOn: LocalDate,
        celebratedWeek: LocalDate?,
        dietDays: Int,
        dietLongestDays: Int,
    )
}

/**
 * OS의 `SharedPreferences`(파일 `growth_entrance`)에 날짜를 ISO 문자열로 저장한다(설계 결정 19).
 * 토큰이나 인증 정보가 아니라 화면 연출용 날짜 두 개다. 읽지 못한 값은 없는 것으로 본다.
 * 회원이 탈퇴하면 그 회원의 값을 지운다([MemberLocalDataCleaner], S15P31E101-286 설계 결정 5).
 */
class SharedPreferencesGrowthEntranceStore
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : GrowthEntranceStore,
        MemberLocalDataCleaner {
        private val preferences = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

        override suspend fun read(memberId: Long?): EntranceMemory =
            withContext(Dispatchers.IO) {
                if (memberId == null || preferences.longOrNull(KEY_MEMBER_ID) != memberId) {
                    return@withContext EMPTY
                }
                EntranceMemory(
                    lastSeenOn = preferences.getString(KEY_LAST_SEEN_ON, null).toLocalDateOrNull(),
                    celebratedWeek = preferences.getString(KEY_CELEBRATED_WEEK, null).toLocalDateOrNull(),
                    lastSeenDietDays = preferences.intOrNull(KEY_LAST_SEEN_DIET_DAYS),
                    lastSeenDietLongestDays = preferences.intOrNull(KEY_LAST_SEEN_DIET_LONGEST_DAYS),
                )
            }

        override suspend fun remember(
            memberId: Long?,
            seenOn: LocalDate,
            celebratedWeek: LocalDate?,
            dietDays: Int,
            dietLongestDays: Int,
        ) {
            if (memberId == null) return
            withContext(Dispatchers.IO) {
                // 주인이 바뀌었으면 앞 회원의 값이 남지 않게 먼저 비운다
                if (preferences.longOrNull(KEY_MEMBER_ID) != memberId) preferences.edit().clear().apply()
                val editor =
                    preferences
                        .edit()
                        .putLong(KEY_MEMBER_ID, memberId)
                        .putString(KEY_LAST_SEEN_ON, seenOn.toString())
                        .putInt(KEY_LAST_SEEN_DIET_DAYS, dietDays)
                        .putInt(KEY_LAST_SEEN_DIET_LONGEST_DAYS, dietLongestDays)
                if (celebratedWeek != null) editor.putString(KEY_CELEBRATED_WEEK, celebratedWeek.toString())
                editor.apply()
            }
        }

        /** 저장해 둔 주인이 [memberId]일 때만 비운다. 다른 회원의 값은 남긴다 */
        override suspend fun clear(memberId: Long) {
            withContext(Dispatchers.IO) {
                if (preferences.longOrNull(KEY_MEMBER_ID) == memberId) preferences.edit().clear().commit()
            }
        }

        /** 저장해 둔 적이 없으면 null이다. 0과 "아직 본 적 없음"을 구분해야 해서 기본값을 쓰지 않는다 */
        private fun SharedPreferences.intOrNull(key: String): Int? = if (contains(key)) getInt(key, 0) else null

        private fun SharedPreferences.longOrNull(key: String): Long? = if (contains(key)) getLong(key, 0) else null

        private fun String?.toLocalDateOrNull(): LocalDate? =
            this?.let {
                try {
                    LocalDate.parse(it)
                } catch (e: DateTimeParseException) {
                    null
                }
            }

        private companion object {
            val EMPTY = EntranceMemory(lastSeenOn = null, celebratedWeek = null)

            const val FILE_NAME = "growth_entrance"
            const val KEY_MEMBER_ID = "member_id"
            const val KEY_LAST_SEEN_ON = "last_seen_on"
            const val KEY_CELEBRATED_WEEK = "celebrated_week"
            const val KEY_LAST_SEEN_DIET_DAYS = "last_seen_diet_days"
            const val KEY_LAST_SEEN_DIET_LONGEST_DAYS = "last_seen_diet_longest_days"
        }
    }
