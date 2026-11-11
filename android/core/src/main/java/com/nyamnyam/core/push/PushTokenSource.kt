package com.nyamnyam.core.push

/**
 * 이 설치의 Firebase 설치 ID와 FCM 토큰을 읽는다(REQ-MEMBER-12, 플랜 S15P31E101-363 D1). 구현은 Firebase를 쓰는 :app에 있다.
 * :core는 Firebase를 직접 알지 않는다(ADR-0030 결정 2). 읽지 못하면 예외를 던진다.
 */
interface PushTokenSource {
    /** Firebase 설치 ID(FID). 서버가 이 값으로 폰을 구분한다(Q-MEMBER-15) */
    suspend fun installId(): String

    /** FCM이 이 설치에 발급한 토큰 */
    suspend fun token(): String

    /**
     * 이 설치의 FCM 토큰을 무효로 만든다(S15P31E101-632). 지운 토큰으로 보낸 알림은 FCM이 거절하고, 서버는 그 기기를 지운다.
     * 다음 [token]은 새 토큰을 돌려준다. 설치 ID는 그대로 둔다. 지우지 못하면 예외를 던진다
     */
    suspend fun deleteToken()
}
