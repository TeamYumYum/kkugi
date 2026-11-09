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
     * @param workoutWeeks 이번에 본 운동 주수다. 이전 호출과의 호환을 위해 null이면 저장하지 않는다.
     * @param workoutLongestWeeks 이번에 본 운동 최고 주수다. null이면 저장하지 않는다.
     */
    suspend fun remember(
        memberId: Long?,
        seenOn: LocalDate,
        celebratedWeek: LocalDate?,
        dietDays: Int,
        dietLongestDays: Int,
        workoutWeeks: Int? = null,
        workoutLongestWeeks: Int? = null,
    )

    /**
     * 획득 시트로 띄워 준 뱃지 종류를 기존 기록에 더한다. 덮어쓰지 않고 더하기만 해서, 하나를 띄울 때마다 불러도
     * 앞서 띄운 기록이 사라지지 않는다(S15P31E101-301 설계 결정 5).
     *
     * @param memberId 지금 로그인한 회원. null이면 아무것도 적지 않는다
     * @param codes 이번에 본 것으로 적을 뱃지 종류. 빈 집합도 초기 확인 기록으로 저장한다
     */
    suspend fun rememberShownBadges(
        memberId: Long?,
        codes: Set<String>,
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
                    shownBadgeCodes = preferences.stringSetOrNull(KEY_SHOWN_BADGE_CODES),
                    lastSeenWorkoutWeeks = preferences.intOrNull(KEY_LAST_SEEN_WORKOUT_WEEKS),
                    lastSeenWorkoutLongestWeeks = preferences.intOrNull(KEY_LAST_SEEN_WORKOUT_LONGEST_WEEKS),
                )
            }

        override suspend fun remember(
            memberId: Long?,
            seenOn: LocalDate,
            celebratedWeek: LocalDate?,
            dietDays: Int,
            dietLongestDays: Int,
            workoutWeeks: Int?,
            workoutLongestWeeks: Int?,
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
                if (workoutWeeks != null) editor.putInt(KEY_LAST_SEEN_WORKOUT_WEEKS, workoutWeeks)
                if (workoutLongestWeeks != null) editor.putInt(KEY_LAST_SEEN_WORKOUT_LONGEST_WEEKS, workoutLongestWeeks)
                editor.apply()
            }
        }

        override suspend fun rememberShownBadges(
            memberId: Long?,
            codes: Set<String>,
        ) {
            if (memberId == null) return
            withContext(Dispatchers.IO) {
                // 주인이 바뀌었으면 앞 회원의 값이 남지 않게 먼저 비운다
                if (preferences.longOrNull(KEY_MEMBER_ID) != memberId) preferences.edit().clear().apply()
                val merged = preferences.stringSetOrNull(KEY_SHOWN_BADGE_CODES).orEmpty() + codes
                preferences
                    .edit()
                    .putLong(KEY_MEMBER_ID, memberId)
                    .putStringSet(KEY_SHOWN_BADGE_CODES, merged)
                    .apply()
            }
        }

        /**
         * 로그아웃·인증 만료 때 이 파일을 통째로 비운다(S15P31E101-306). 이 파일은 [KEY_MEMBER_ID]로 주인을 한 명만 두므로
         * 남아 있는 값은 모두 지금 로그아웃하는 회원의 것이다. 로그아웃 시점에는 회원 식별자를 받지 못해 주인을 가릴 수도 없다.
         *
         * 같은 회원이 다시 로그인하면 걷기와 주간 축하가 한 번 더 나올 수 있다. 다시 나와도 회원이 잃는 것이 없어 받아들인다.
         * 뱃지 획득 시트는 다시 뜨지 않는다. 기록이 비면 "적은 적 없음"이 되어 지금 받은 뱃지를 모두 본 것으로 적기 때문이다
         * (S15P31E101-301 설계 결정 3).
         */
        override suspend fun clearOnSignOut() {
            withContext(Dispatchers.IO) { preferences.edit().clear().commit() }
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

        /**
         * 저장해 둔 적이 없으면 null이다. "아직 아무 뱃지도 띄우지 않음"(빈 집합)과 "저장한 적 없음"을 구분해야 한다.
         * 앞은 다음 뱃지를 띄우고, 뒤는 지금 받은 것을 모두 본 것으로 적는다(설계 결정 3).
         */
        private fun SharedPreferences.stringSetOrNull(key: String): Set<String>? =
            if (contains(key)) getStringSet(key, emptySet()).orEmpty() else null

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
            const val KEY_LAST_SEEN_WORKOUT_WEEKS = "last_seen_workout_weeks"
            const val KEY_LAST_SEEN_WORKOUT_LONGEST_WEEKS = "last_seen_workout_longest_weeks"
            const val KEY_SHOWN_BADGE_CODES = "shown_badge_codes"
        }
    }
