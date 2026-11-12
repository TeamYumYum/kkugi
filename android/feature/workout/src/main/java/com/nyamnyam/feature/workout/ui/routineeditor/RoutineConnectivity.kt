package com.nyamnyam.feature.workout.ui.routineeditor

import android.annotation.SuppressLint
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * 기기가 지금 인터넷에 연결돼 있는지. 루틴 쓰기는 연결돼 있을 때만 되므로(REQ-WORKOUT-02·20) 편집 화면(W3′-3)과
 * 루틴 메뉴(W19)가 들어오자마자 막는 데 쓴다. 판단할 수 없으면(권한 없음 등) 연결돼 있다고 보고 서버 응답에 맡긴다.
 * 연결 상태 권한(ACCESS_NETWORK_STATE)은 WorkManager가 앱 매니페스트에 넣는다. 이 모듈은 권한을 새로 선언하지 않으므로
 * lint의 MissingPermission을 끈다. 권한이 없어 예외가 나면 runCatching이 받아 연결돼 있다고 본다.
 */
@SuppressLint("MissingPermission")
@Composable
internal fun rememberIsOnline(): Boolean {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(ConnectivityManager::class.java) }
    var online by remember(manager) { mutableStateOf(manager?.isOnlineNow() ?: true) }
    DisposableEffect(manager) {
        if (manager == null) return@DisposableEffect onDispose { }
        val callback =
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    online = manager.isOnlineNow()
                }

                override fun onLost(network: Network) {
                    online = manager.isOnlineNow()
                }

                override fun onCapabilitiesChanged(
                    network: Network,
                    networkCapabilities: NetworkCapabilities,
                ) {
                    online = manager.isOnlineNow()
                }
            }
        val registered = runCatching { manager.registerDefaultNetworkCallback(callback) }.isSuccess
        onDispose { if (registered) runCatching { manager.unregisterNetworkCallback(callback) } }
    }
    return online
}

@SuppressLint("MissingPermission")
private fun ConnectivityManager.isOnlineNow(): Boolean =
    runCatching {
        val network = activeNetwork ?: return@runCatching false
        getNetworkCapabilities(network)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }.getOrDefault(true)
