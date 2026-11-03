package com.nyamnyam.core.push

import com.nyamnyam.core.auth.CurrentMemberProvider
import kotlinx.coroutines.CancellationException

enum class PushDestination(
    val value: String,
) {
    HOME("last-meal-home"),
}

/** 알림을 화면에 게시한다. 같은 [key]의 알림은 덮어쓴다. 구현은 :app에 있고(알림 아이콘과 문구가 :app 리소스에 있다) 테스트는 가짜 구현을 넣는다 */
interface PushNotificationPoster {
    fun post(
        key: String,
        title: String,
        body: String,
        destination: PushDestination? = null,
    )
}

/**
 * 받은 데이터 메시지를 표시할지 정한다(REQ-MEMBER-12, 모델 문서 2.2 발송 규칙·4장 받은 알림 표시, 플랜 S15P31E101-363 D7).
 *
 * 서버는 데이터 메시지에 `memberId`, `key`, `title`, `body`를 싣는다(S15P31E101-362 D6과 같은 이름). 대상 회원이 지금 로그인한 회원과
 * 같을 때만 게시한다. 로그아웃 직전 해제가 실패해 남은 기기나, 계정을 바꾼 폰에 이전 회원의 알림이 뜨지 않게 하기 위해서다(Q-MEMBER-15).
 * 필드가 없거나 잘못되면 버린다.
 */
class PushMessagePresenter(
    private val currentMember: CurrentMemberProvider,
    private val poster: PushNotificationPoster,
) {
    suspend fun present(data: Map<String, String>) {
        val target = data[MEMBER_ID]?.toLongOrNull() ?: return
        val key = data[KEY]?.takeIf { it.isNotBlank() } ?: return
        val title = data[TITLE]?.takeIf { it.isNotBlank() } ?: return
        val current =
            try {
                currentMember.currentMemberId()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            } ?: return
        if (current != target) return
        poster.post(
            key = key,
            title = title,
            body = data[BODY].orEmpty(),
            destination = if (data[TYPE] == "LAST_MEAL") PushDestination.HOME else null,
        )
    }

    companion object {
        const val MEMBER_ID = "memberId"
        const val KEY = "key"
        const val TITLE = "title"
        const val BODY = "body"
        const val TYPE = "type"
    }
}
