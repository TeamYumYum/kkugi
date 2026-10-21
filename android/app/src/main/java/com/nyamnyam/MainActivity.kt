package com.nyamnyam

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.nyamnyam.core.auth.AuthSession
import com.nyamnyam.designsystem.theme.KkugiTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    /** 로그인 상태. 내비게이션 그래프가 로그아웃 상태에서 보호 화면을 막는 데 쓴다(S15P31E101-134 설계 결정 7) */
    @Inject
    lateinit var authSession: AuthSession

    override fun onCreate(savedInstanceState: Bundle?) {
        // 꾸기는 라이트 고정이라(결정 8) 상태 표시줄·내비게이션 막대 아이콘을 어둡게 둔다
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent {
            val authState by authSession.state.collectAsState()
            // 시작 화면을 건너뛴 복원(프로세스 재생성)에서도 토큰이 없으면 로그인으로 가도록 처음 한 번 읽는다
            LaunchedEffect(authSession) { authSession.load() }
            KkugiTheme {
                // 화면 배경(bg-layer-default)과 기본 글자색(fg-neutral)을 앱 전체에 깐다
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = KkugiTheme.colors.bgLayerDefault,
                    contentColor = KkugiTheme.colors.fgNeutral,
                ) {
                    // 시스템 바 여백은 앱 루트에서 한 번만 처리한다. 화면 코드는 따로 처리하지 않는다.
                    // edge-to-edge는 API 35 이상에서 강제되고 그 아래는 enableEdgeToEdge로 켜지므로, 어느 버전에서도 화면이 시스템 바와 겹치지 않게 한다.
                    // 공통 앱바·하단 탭 바도 이 처리를 전제로 만들었다. 상태 표시줄 뒤까지 색을 채우는 화면이 생기면 다시 정한다
                    Box(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                        NyamNavHost(authState = authState)
                    }
                }
            }
        }
    }
}
