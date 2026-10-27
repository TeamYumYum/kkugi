package com.nyamnyam.core.auth

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first

/**
 * 로그인한 회원의 비밀이 아닌 상태. 토큰과 달리 평문으로 둔다(S15P31E101-133 설계 결정 4).
 *
 * @property onboarded 로그인 응답의 온보딩 여부. 앱 시작 화면을 고를 때 쓴다(REQ-MEMBER-07). 온보딩을 마치면 S15P31E101-149가 참으로 바꾼다
 * @property lastProvider 마지막으로 로그인한 제공자(`kakao`, `google`). 로그인 화면의 "최근 로그인" 표시에 쓰며 로그아웃해도 남긴다
 * @property socialName 소셜 계정이 준 표시 이름. 온보딩 닉네임 기본값이며(Q-MEMBER-07) 서버에는 보내지 않는다
 * @property memberId 로그인 응답의 회원 ID. 로컬 운동 기록의 주인을 가른다(Q-WORKOUT-27). 로그아웃하면 비운다
 */
data class MemberSession(
    val onboarded: Boolean = false,
    val lastProvider: String? = null,
    val socialName: String? = null,
    val memberId: Long? = null,
)

/** [MemberSession] 저장소. */
interface MemberSessionStore {
    suspend fun read(): MemberSession

    suspend fun update(transform: (MemberSession) -> MemberSession)
}

/** [MemberSessionStore] 구현. DataStore 파일 하나에 둔다. */
class DataStoreMemberSessionStore(
    private val dataStore: DataStore<Preferences>,
) : MemberSessionStore {
    override suspend fun read(): MemberSession = dataStore.data.first().toSession()

    override suspend fun update(transform: (MemberSession) -> MemberSession) {
        dataStore.edit { preferences ->
            val updated = transform(preferences.toSession())
            preferences[ONBOARDED] = updated.onboarded
            preferences.putOrRemove(LAST_PROVIDER, updated.lastProvider)
            preferences.putOrRemove(SOCIAL_NAME, updated.socialName)
            if (updated.memberId == null) preferences.remove(MEMBER_ID) else preferences[MEMBER_ID] = updated.memberId
        }
    }

    private fun Preferences.toSession(): MemberSession =
        MemberSession(
            onboarded = this[ONBOARDED] ?: false,
            lastProvider = this[LAST_PROVIDER],
            socialName = this[SOCIAL_NAME],
            memberId = this[MEMBER_ID],
        )

    private fun androidx.datastore.preferences.core.MutablePreferences.putOrRemove(
        key: Preferences.Key<String>,
        value: String?,
    ) {
        if (value == null) remove(key) else this[key] = value
    }

    companion object {
        const val FILE_NAME = "member_session"

        private val ONBOARDED = booleanPreferencesKey("onboarded")
        private val LAST_PROVIDER = stringPreferencesKey("last_provider")
        private val SOCIAL_NAME = stringPreferencesKey("social_name")
        private val MEMBER_ID = longPreferencesKey("member_id")
    }
}
