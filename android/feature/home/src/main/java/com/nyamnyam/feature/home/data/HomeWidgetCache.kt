package com.nyamnyam.feature.home.data

import android.content.Context
import android.content.SharedPreferences
import com.nyamnyam.feature.home.data.model.HomeWidgetSnapshot
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject

/**
 * 폰 홈 화면 위젯이 마지막으로 받은 표시값 저장소(ADR-0032 결정 2). 앱 홈은 기기 저장을 두지 않는다(ADR-0028).
 * 위젯 표시값만 예외다. 로그아웃·탈퇴 때 정리기가 [clear]를 부른다.
 */
interface HomeWidgetCache {
    /** 저장된 값. 없거나 일부를 읽지 못하면 null이다 */
    suspend fun read(): HomeWidgetSnapshot?

    suspend fun write(snapshot: HomeWidgetSnapshot)

    suspend fun clear()
}

/**
 * [HomeWidgetCache] 구현. OS의 `SharedPreferences`(파일 `home_widget`)에 둔다.
 * 토큰이나 인증 정보가 아니라 하루 칼로리 합계와 스트릭 숫자다. 읽지 못한 값은 없는 것으로 본다.
 */
class SharedPreferencesHomeWidgetCache
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : HomeWidgetCache {
        private val preferences = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

        override suspend fun read(): HomeWidgetSnapshot? =
            withContext(Dispatchers.IO) {
                runCatching { preferences.toSnapshot() }.getOrNull()
            }

        override suspend fun write(snapshot: HomeWidgetSnapshot) {
            withContext(Dispatchers.IO) {
                preferences
                    .edit()
                    .clear()
                    .putLong(KEY_MEMBER_ID, snapshot.memberId)
                    .putString(KEY_DATE, snapshot.date.toString())
                    .putBoolean(KEY_GOAL_READY, snapshot.goalReady)
                    .apply { snapshot.targetKcal?.let { putInt(KEY_TARGET_KCAL, it) } }
                    .putInt(KEY_INTAKE_KCAL, snapshot.intakeKcal)
                    .putInt(KEY_DIET_DAYS, snapshot.dietDays)
                    .putInt(KEY_WORKOUT_WEEKS, snapshot.workoutWeeks)
                    .putLong(KEY_LOADED_AT, snapshot.loadedAt.toEpochMilli())
                    .commit()
            }
        }

        override suspend fun clear() {
            withContext(Dispatchers.IO) { preferences.edit().clear().commit() }
        }

        private fun SharedPreferences.toSnapshot(): HomeWidgetSnapshot? {
            val required = listOf(KEY_MEMBER_ID, KEY_DATE, KEY_GOAL_READY, KEY_INTAKE_KCAL, KEY_DIET_DAYS, KEY_WORKOUT_WEEKS, KEY_LOADED_AT)
            if (!required.all(::contains)) return null
            return HomeWidgetSnapshot(
                memberId = getLong(KEY_MEMBER_ID, 0),
                date = LocalDate.parse(getString(KEY_DATE, null)),
                goalReady = getBoolean(KEY_GOAL_READY, false),
                targetKcal = if (contains(KEY_TARGET_KCAL)) getInt(KEY_TARGET_KCAL, 0) else null,
                intakeKcal = getInt(KEY_INTAKE_KCAL, 0),
                dietDays = getInt(KEY_DIET_DAYS, 0),
                workoutWeeks = getInt(KEY_WORKOUT_WEEKS, 0),
                loadedAt = Instant.ofEpochMilli(getLong(KEY_LOADED_AT, 0)),
            )
        }

        private companion object {
            const val FILE_NAME = "home_widget"
            const val KEY_MEMBER_ID = "member_id"
            const val KEY_DATE = "date"
            const val KEY_GOAL_READY = "goal_ready"
            const val KEY_TARGET_KCAL = "target_kcal"
            const val KEY_INTAKE_KCAL = "intake_kcal"
            const val KEY_DIET_DAYS = "diet_days"
            const val KEY_WORKOUT_WEEKS = "workout_weeks"
            const val KEY_LOADED_AT = "loaded_at"
        }
    }
