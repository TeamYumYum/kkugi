package com.nyamnyam.feature.coaching.data

import android.content.Context
import com.nyamnyam.core.auth.MemberLocalDataCleaner
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeParseException
import javax.inject.Inject

/**
 * 회원이 마지막으로 연 리포트의 주를 기기에 기억한다(플랜 S15P31E101-461 D7, 모델 문서 4장 "열어 본 리포트").
 * 서버에는 열람 여부를 남기지 않는다. [DefaultWeeklyReportRepository]만 쓴다.
 */
interface WeeklyReportSeenStore {
    /**
     * 기억한 주를 읽는다. 저장해 둔 주인이 [memberId]와 다르면 기억이 없는 것으로 본다.
     * 같은 기기에서 계정을 바꿨을 때 앞 회원의 기억이 뒤 회원의 카드를 숨기지 않게 하기 위해서다.
     *
     * @param memberId 지금 로그인한 회원. 로그아웃 상태이면 null이고, 그때도 기억이 없는 것으로 본다
     */
    suspend fun read(memberId: Long?): LocalDate?

    /** [memberId] 회원이 [weekStartDate] 주의 리포트를 열었다. null 회원이면 적지 않는다 */
    suspend fun remember(
        memberId: Long?,
        weekStartDate: LocalDate,
    )
}

/**
 * OS의 `SharedPreferences`(파일 `coaching_weekly_report`)에 주를 ISO 날짜로 저장한다. `GrowthEntranceStore`와 같은 방식이다.
 * 화면 표시용 날짜 하나라 인증 정보가 아니다. 읽지 못한 값은 없는 것으로 본다.
 * 탈퇴·로그아웃 때 [MemberLocalDataCleaner]로 비운다.
 */
class SharedPreferencesWeeklyReportSeenStore
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : WeeklyReportSeenStore,
        MemberLocalDataCleaner {
        private val preferences = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

        override suspend fun read(memberId: Long?): LocalDate? =
            withContext(Dispatchers.IO) {
                if (memberId == null || !preferences.contains(KEY_MEMBER_ID)) return@withContext null
                if (preferences.getLong(KEY_MEMBER_ID, 0) != memberId) return@withContext null
                preferences.getString(KEY_WEEK, null)?.let {
                    try {
                        LocalDate.parse(it)
                    } catch (e: DateTimeParseException) {
                        null
                    }
                }
            }

        override suspend fun remember(
            memberId: Long?,
            weekStartDate: LocalDate,
        ) {
            if (memberId == null) return
            withContext(Dispatchers.IO) {
                preferences
                    .edit()
                    .clear()
                    .putLong(KEY_MEMBER_ID, memberId)
                    .putString(KEY_WEEK, weekStartDate.toString())
                    .apply()
            }
        }

        /** 로그아웃·인증 만료 때 비운다. 주인이 한 명뿐이라 남은 값은 로그아웃하는 회원의 것이다 */
        override suspend fun clearOnSignOut() {
            withContext(Dispatchers.IO) { preferences.edit().clear().commit() }
        }

        /** 저장해 둔 주인이 [memberId]일 때만 비운다 */
        override suspend fun clear(memberId: Long) {
            withContext(Dispatchers.IO) {
                if (preferences.contains(KEY_MEMBER_ID) && preferences.getLong(KEY_MEMBER_ID, 0) == memberId) {
                    preferences.edit().clear().commit()
                }
            }
        }

        private companion object {
            const val FILE_NAME = "coaching_weekly_report"
            const val KEY_MEMBER_ID = "member_id"
            const val KEY_WEEK = "last_opened_week"
        }
    }
