package com.nyamnyam.core.auth

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * [AuthTokenStore] 구현. 두 토큰을 [cipher]로 암호화해 DataStore에 둔다. 원문은 메모리에만 있다.
 *
 * - 읽기·저장·지우기·교체는 [mutex]로 한 번에 하나씩 해서 메모리와 디스크가 어긋나지 않게 한다. 재발급(S15P31E101-134)이 겹쳐도 같다.
 * - 복호화에 실패하면(Keystore 초기화, 암호문 손상) 키를 버리고 저장 값을 지운 뒤 로그아웃 상태로 본다(플랜 5-1).
 * - 암호화에 실패하면 키를 버리고 한 번만 다시 시도한다. 그래도 실패하면 예외를 그대로 던진다.
 */
class DataStoreAuthTokenStore(
    private val dataStore: DataStore<Preferences>,
    private val cipher: TokenCipher,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AuthTokenStore {
    private val mutex = Mutex()

    @Volatile
    private var cached: AuthTokens? = null

    /** 디스크를 한 번이라도 읽었거나 썼는지. 거짓이면 [accessTokenForRequest]가 디스크에서 읽는다 */
    @Volatile
    private var loaded = false

    override suspend fun read(): AuthTokens? = mutex.withLock { withContext(ioDispatcher) { readLocked() } }

    override suspend fun save(tokens: AuthTokens) {
        mutex.withLock { withContext(ioDispatcher) { saveLocked(tokens) } }
    }

    override suspend fun clear() {
        mutex.withLock { withContext(ioDispatcher) { clearLocked() } }
    }

    override suspend fun replaceIfRefreshMatches(
        expectedRefreshToken: String,
        tokens: AuthTokens,
    ): Boolean =
        mutex.withLock {
            withContext(ioDispatcher) {
                val current = if (loaded) cached else readLocked()
                if (current?.refreshToken != expectedRefreshToken) return@withContext false
                saveLocked(tokens)
                true
            }
        }

    override fun accessTokenForRequest(): String? {
        if (!loaded) runBlocking { read() }
        return cached?.accessToken
    }

    private suspend fun readLocked(): AuthTokens? {
        val preferences = dataStore.data.first()
        val access = preferences[ACCESS_TOKEN]
        val refresh = preferences[REFRESH_TOKEN]
        if (access == null || refresh == null) {
            cached = null
            loaded = true
            return null
        }
        val tokens =
            try {
                AuthTokens(accessToken = cipher.decrypt(access), refreshToken = cipher.decrypt(refresh))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                cipher.reset()
                clearLocked()
                return null
            }
        cached = tokens
        loaded = true
        return tokens
    }

    private suspend fun saveLocked(tokens: AuthTokens) {
        val access = encryptOrRetry(tokens.accessToken)
        val refresh = encryptOrRetry(tokens.refreshToken)
        dataStore.edit {
            it[ACCESS_TOKEN] = access
            it[REFRESH_TOKEN] = refresh
        }
        cached = tokens
        loaded = true
    }

    private suspend fun clearLocked() {
        dataStore.edit {
            it.remove(ACCESS_TOKEN)
            it.remove(REFRESH_TOKEN)
        }
        cached = null
        loaded = true
    }

    private fun encryptOrRetry(plain: String): String =
        try {
            cipher.encrypt(plain)
        } catch (e: Exception) {
            cipher.reset()
            cipher.encrypt(plain)
        }

    companion object {
        /** DataStore 파일 이름. 기기 이전 제외 규칙(app의 data_extraction_rules)이 이 이름을 쓴다 */
        const val FILE_NAME = "auth_tokens"

        private val ACCESS_TOKEN = stringPreferencesKey("access_token")
        private val REFRESH_TOKEN = stringPreferencesKey("refresh_token")
    }
}
