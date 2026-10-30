package com.nyamnyam.core.push

/**
 * 알림 기기 등록을 요청하고 해제한다(REQ-MEMBER-12). 로그인·온보딩 흐름이 부른다. 구현은 [PushDeviceSync]이고, 테스트는 가짜 구현을 넣는다.
 */
interface PushDeviceRegistrar {
    /** 등록을 요청하고 기다리지 않는다. 실패해도 던지지 않는다(플랜 S15P31E101-363 D3) */
    fun requestSync()

    /** 이 폰을 서버의 알림 기기에서 뺀다. 실패해도 던지지 않는다. 로그아웃 직전에 부른다(docs/design/auth.md 5.4) */
    suspend fun unregister()
}
