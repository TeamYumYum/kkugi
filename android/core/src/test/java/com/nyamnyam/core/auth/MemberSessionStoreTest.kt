package com.nyamnyam.core.auth

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** 세션 저장소가 회원 ID를 DataStore에 쓰고 읽고 지운다(S15P31E101-250, 리뷰 R1 F2). 파일 DataStore 대신 메모리 DataStore를 쓴다 */
class MemberSessionStoreTest {
    private class InMemoryDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: StateFlow<Preferences> get() = state

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            transform(state.value).also { state.value = it }
    }

    private val store = DataStoreMemberSessionStore(InMemoryDataStore())

    @Test
    fun savesReadsAndClearsMemberId() =
        runTest {
            store.update { it.copy(onboarded = true, lastProvider = "kakao", memberId = 42L) }
            assertEquals(MemberSession(onboarded = true, lastProvider = "kakao", memberId = 42L), store.read())

            store.update { it.copy(memberId = null) }
            assertEquals(MemberSession(onboarded = true, lastProvider = "kakao"), store.read())
        }
}
