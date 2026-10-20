package com.nyamnyam.core.auth

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 토큰 저장소. 실제 Tink·Keystore와 파일 DataStore는 기기에서 확인한다(플랜 3장 대체 검증).
 * 여기서는 가짜 암호기와 메모리 DataStore로 저장소의 동작만 본다. 파일 DataStore는 Windows JVM에서 같은 파일을 두 번 쓰면
 * 이름 바꾸기가 실패해 개발 PC에서 테스트할 수 없다.
 */
class AuthTokenStoreTest {
    /** 문자열을 뒤집는 가짜 암호기. [failDecrypt]·[failEncryptOnce]로 실패를 흉내 내고, [reset] 횟수를 센다 */
    private class ReversingCipher(
        var failDecrypt: Boolean = false,
        var failEncryptOnce: Boolean = false,
    ) : TokenCipher {
        var resets = 0

        override fun encrypt(plain: String): String {
            if (failEncryptOnce) {
                failEncryptOnce = false
                error("키셋을 열 수 없음")
            }
            return "enc:" + plain.reversed()
        }

        override fun decrypt(cipherText: String): String {
            check(!failDecrypt) { "복호화 실패" }
            return cipherText.removePrefix("enc:").reversed()
        }

        override fun reset() {
            resets++
        }
    }

    /** 값을 메모리에만 두는 DataStore. [reads]는 디스크 읽기 횟수 대신이다 */
    private class InMemoryDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        var reads = 0
        override val data: StateFlow<Preferences>
            get() {
                reads++
                return state
            }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val current = state.value
            yield() // 쓰기가 겹칠 기회를 만든다
            val updated = transform(current)
            state.value = updated
            return updated
        }

        val storedValues: Collection<Any> get() = state.value.asMap().values
    }

    private val dataStore = InMemoryDataStore()
    private val cipher = ReversingCipher()
    private val store = DataStoreAuthTokenStore(dataStore, cipher, Dispatchers.Unconfined)
    private val tokens = AuthTokens(accessToken = "access-1", refreshToken = "refresh-1")

    @Test
    fun saveReadClear() =
        runTest {
            store.save(tokens)
            assertEquals(tokens, store.read())
            assertEquals("access-1", store.accessTokenForRequest())

            store.clear()
            assertNull(store.read())
            assertNull(store.accessTokenForRequest())
        }

    @Test
    fun storesCiphertextOnly() =
        runTest {
            store.save(tokens)

            val stored = dataStore.storedValues.map { it.toString() }
            assertEquals(2, stored.size)
            assertTrue(stored.all { it.startsWith("enc:") })
            assertFalse(stored.any { it.contains("access-1") || it.contains("refresh-1") })
        }

    @Test
    fun decryptFailureMeansSignedOut() =
        runTest {
            store.save(tokens)

            cipher.failDecrypt = true
            assertNull(store.read())
            assertNull(store.accessTokenForRequest())

            cipher.failDecrypt = false
            assertNull(store.read())
            assertTrue(dataStore.storedValues.isEmpty())
        }

    @Test
    fun decryptFailureResetsKeySoNextSaveWorks() =
        runTest {
            store.save(tokens)
            cipher.failDecrypt = true

            assertNull(store.read())
            assertEquals(1, cipher.resets)

            cipher.failDecrypt = false
            store.save(tokens)
            assertEquals(tokens, store.read())
        }

    @Test
    fun encryptFailureResetsAndRetriesOnce() =
        runTest {
            cipher.failEncryptOnce = true

            store.save(tokens)

            assertEquals(1, cipher.resets)
            assertEquals(tokens, store.read())
        }

    @Test
    fun requestTokenLoadsFromDiskOnceWithoutRead() {
        runBlocking { DataStoreAuthTokenStore(dataStore, cipher, Dispatchers.Unconfined).save(tokens) }
        val restored = DataStoreAuthTokenStore(dataStore, cipher, Dispatchers.Unconfined)
        val readsBefore = dataStore.reads

        assertEquals("access-1", restored.accessTokenForRequest())
        assertEquals("access-1", restored.accessTokenForRequest())
        assertEquals(readsBefore + 1, dataStore.reads)
    }

    @Test
    fun overlappingSavesKeepMemoryAndDiskTogether() =
        runTest {
            val saved = (1..20).map { AuthTokens("access-$it", "refresh-$it") }

            saved.map { async { store.save(it) } }.awaitAll()

            val inMemory = store.accessTokenForRequest()
            assertEquals(inMemory, store.read()?.accessToken)
        }
}
