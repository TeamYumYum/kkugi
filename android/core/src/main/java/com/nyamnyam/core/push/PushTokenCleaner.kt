package com.nyamnyam.core.push

import com.nyamnyam.core.auth.MemberLocalDataCleaner

/**
 * 로그아웃·인증 만료·탈퇴 때 이 폰의 FCM 토큰 삭제를 시작한다(S15P31E101-632). 기기 해제가 실패해 서버에 기기가 남아도,
 * 지운 토큰으로 보낸 알림은 FCM이 거절하고 서버가 그 기기를 지운다. 삭제가 실패하거나 끝나기 전에 앱이 끝나면 다시 시도하지 않는다.
 * 그때 남은 알림은 [PushMessagePresenter]가 지금 회원 것이 아니면 보이지 않는다.
 *
 * 정리기는 로그아웃 잠금 안이나 OkHttp 스레드에서 불린다. 삭제는 Firebase 네트워크 호출이라 오프라인이면 오래 걸릴 수 있어 시작만 하고
 * 바로 돌아온다(플랜 D3). 삭제와 다음 등록의 순서는 [startDelete]를 받는 쪽(`PushDeviceSync.deleteTokenInBackground`)이 맞춘다.
 */
class PushTokenCleaner(
    private val startDelete: () -> Unit,
) : MemberLocalDataCleaner {
    override suspend fun clear(memberId: Long) = startDelete()

    override suspend fun clearOnSignOut() = startDelete()
}
