package com.nyamnyam.core.badge

import android.content.Context
import android.content.SharedPreferences
import com.nyamnyam.core.auth.CurrentMemberProvider
import com.nyamnyam.core.auth.MemberLocalDataCleaner
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 뱃지 획득 시트로 이미 보여 준 뱃지 종류를 기기에 적어 둔다(REQ-GROWTH-08, S15P31E101-675).
 *
 * 식사 저장·운동 종료 화면과 성장 탭이 같은 기록을 쓴다. 한 곳에서 본 뱃지를 다른 곳이 다시 띄우지 않기 위해서다.
 * feature 사이에는 의존이 없으므로 기록은 :core에 둔다.
 * 지금 로그인한 회원의 기록만 읽고 쓴다. 같은 폰에서 계정을 바꾸면 앞 회원의 기록은 보이지 않는다.
 */
interface ShownBadgeStore {
    /**
     * 이미 보여 준 뱃지 종류. 이 기기에 이 회원의 기록을 만든 적이 없으면 null이다.
     * null과 빈 집합은 다르다. 성장 탭은 null이면 지금 받은 뱃지를 모두 본 것으로 적고 아무것도 띄우지 않는다.
     */
    suspend fun read(): Set<String>?

    /** 기록에 [codes]를 더한다. 기록이 없으면 새로 만든다. 빈 집합도 "기록을 만들었음"으로 저장한다. 성장 탭이 쓴다 */
    suspend fun remember(codes: Set<String>)

    /**
     * 기록이 이미 있을 때만 [codes]를 더한다. 식사 저장·운동 종료 화면이 시트를 띄울 때 쓴다.
     * 기록이 없을 때 먼저 만들면, 성장 탭이 처음 열릴 때 예전에 받은 뱃지를 모두 새 뱃지로 보고 줄줄이 띄운다.
     * 기록이 없으면 성장 탭이 처음 열릴 때 지금 받은 뱃지를 모두 본 것으로 적으므로, 여기서 적지 않아도 다시 뜨지 않는다.
     */
    suspend fun rememberIfStarted(codes: Set<String>)
}

/**
 * [ShownBadgeStore]를 OS의 `SharedPreferences`(파일 `shown_badges`)에 둔다. 주인 회원 번호를 함께 적는다.
 * 로그아웃·인증 만료와 탈퇴 때 [MemberLocalDataCleaner]로 비운다. 다시 로그인하면 성장 탭이 기록을 새로 만든다.
 */
@Singleton
class SharedPreferencesShownBadgeStore
    @Inject
    constructor(
        @ApplicationContext context: Context,
        private val currentMember: CurrentMemberProvider,
    ) : ShownBadgeStore,
        MemberLocalDataCleaner {
        private val preferences = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

        override suspend fun read(): Set<String>? {
            val memberId = currentMember.currentMemberId() ?: return null
            return withContext(Dispatchers.IO) {
                if (preferences.ownerId() != memberId || !preferences.contains(KEY_CODES)) {
                    null
                } else {
                    preferences.getStringSet(KEY_CODES, emptySet()).orEmpty().toSet()
                }
            }
        }

        override suspend fun remember(codes: Set<String>) {
            val memberId = currentMember.currentMemberId() ?: return
            withContext(Dispatchers.IO) {
                synchronized(preferences) {
                    // 주인이 바뀌었으면 앞 회원의 값이 남지 않게 먼저 비운다
                    if (preferences.ownerId() != memberId) preferences.edit().clear().commit()
                    write(memberId, preferences.getStringSet(KEY_CODES, emptySet()).orEmpty() + codes)
                }
            }
        }

        override suspend fun rememberIfStarted(codes: Set<String>) {
            if (codes.isEmpty()) return
            val memberId = currentMember.currentMemberId() ?: return
            withContext(Dispatchers.IO) {
                synchronized(preferences) {
                    if (preferences.ownerId() != memberId || !preferences.contains(KEY_CODES)) return@withContext
                    write(memberId, preferences.getStringSet(KEY_CODES, emptySet()).orEmpty() + codes)
                }
            }
        }

        override suspend fun clearOnSignOut() {
            withContext(Dispatchers.IO) { preferences.edit().clear().commit() }
        }

        /** 저장해 둔 주인이 [memberId]일 때만 비운다. 다른 회원의 값은 남긴다 */
        override suspend fun clear(memberId: Long) {
            withContext(Dispatchers.IO) {
                if (preferences.ownerId() == memberId) preferences.edit().clear().commit()
            }
        }

        private fun write(
            memberId: Long,
            codes: Set<String>,
        ) {
            // getStringSet이 돌려준 집합을 그대로 고쳐 쓰면 저장되지 않을 수 있어 새 집합으로 넣는다
            preferences
                .edit()
                .putLong(KEY_MEMBER_ID, memberId)
                .putStringSet(KEY_CODES, HashSet(codes))
                .commit()
        }

        private fun SharedPreferences.ownerId(): Long? = if (contains(KEY_MEMBER_ID)) getLong(KEY_MEMBER_ID, 0) else null

        private companion object {
            const val FILE_NAME = "shown_badges"
            const val KEY_MEMBER_ID = "member_id"
            const val KEY_CODES = "codes"
        }
    }
