package com.nyamnyam.core.push

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.first

/**
 * 알림 권한을 이 폰에서 이미 물었는지(Q-MEMBER-16, 플랜 S15P31E101-363 U3·U4). 권한이 기기 단위이므로 기록도 기기 단위이고, 로그아웃·탈퇴로
 * 지우지 않는다. 허용·거절·"나중에" 모두 물은 것으로 친다.
 */
interface NotificationPromptStore {
    suspend fun asked(): Boolean

    suspend fun markAsked()
}

/** [NotificationPromptStore] 구현. 세션과 다른 DataStore 파일에 둬 로그아웃 정리에 걸리지 않는다 */
class DataStoreNotificationPromptStore(
    private val dataStore: DataStore<Preferences>,
) : NotificationPromptStore {
    override suspend fun asked(): Boolean = dataStore.data.first()[ASKED] ?: false

    override suspend fun markAsked() {
        dataStore.edit { it[ASKED] = true }
    }

    companion object {
        const val FILE_NAME = "notification_prompt"

        private val ASKED = booleanPreferencesKey("asked")
    }
}
