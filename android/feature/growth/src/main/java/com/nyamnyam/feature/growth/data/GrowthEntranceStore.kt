package com.nyamnyam.feature.growth.data

import android.content.Context
import com.nyamnyam.feature.growth.data.model.EntranceMemory
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeParseException
import javax.inject.Inject

/** [EntranceMemory]를 기기에 읽고 쓰는 곳. [DefaultGrowthRepository]만 쓴다(규칙 viewmodel-repository-only). */
interface GrowthEntranceStore {
    suspend fun read(): EntranceMemory

    /**
     * 연출을 시작할 때 부른다. 그래서 도중에 화면을 떠나도 다시 재생하지 않는다(설계 결정 17).
     *
     * @param seenOn 오늘
     * @param celebratedWeek 이번에 축하 컷신을 띄우면 이번 주 월요일, 아니면 null. null이면 이전 값을 그대로 둔다
     */
    suspend fun remember(
        seenOn: LocalDate,
        celebratedWeek: LocalDate?,
    )
}

/**
 * OS의 `SharedPreferences`(파일 `growth_entrance`)에 날짜를 ISO 문자열로 저장한다(설계 결정 19).
 * 토큰이나 인증 정보가 아니라 화면 연출용 날짜 두 개다. 읽지 못한 값은 없는 것으로 본다.
 */
class SharedPreferencesGrowthEntranceStore
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : GrowthEntranceStore {
        private val preferences = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

        override suspend fun read(): EntranceMemory =
            withContext(Dispatchers.IO) {
                EntranceMemory(
                    lastSeenOn = preferences.getString(KEY_LAST_SEEN_ON, null).toLocalDateOrNull(),
                    celebratedWeek = preferences.getString(KEY_CELEBRATED_WEEK, null).toLocalDateOrNull(),
                )
            }

        override suspend fun remember(
            seenOn: LocalDate,
            celebratedWeek: LocalDate?,
        ) {
            withContext(Dispatchers.IO) {
                val editor = preferences.edit().putString(KEY_LAST_SEEN_ON, seenOn.toString())
                if (celebratedWeek != null) editor.putString(KEY_CELEBRATED_WEEK, celebratedWeek.toString())
                editor.apply()
            }
        }

        private fun String?.toLocalDateOrNull(): LocalDate? =
            this?.let {
                try {
                    LocalDate.parse(it)
                } catch (e: DateTimeParseException) {
                    null
                }
            }

        private companion object {
            const val FILE_NAME = "growth_entrance"
            const val KEY_LAST_SEEN_ON = "last_seen_on"
            const val KEY_CELEBRATED_WEEK = "celebrated_week"
        }
    }
