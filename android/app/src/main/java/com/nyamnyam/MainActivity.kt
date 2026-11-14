package com.nyamnyam

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.nyamnyam.core.auth.AuthSession
import com.nyamnyam.core.auth.AuthState
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.home.ui.widget.HomeWidgetDestination
import com.nyamnyam.feature.home.ui.widget.HomeWidgetUpdater
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    /** 로그인 상태. 내비게이션 그래프가 로그아웃 상태에서 보호 화면을 막는 데 쓴다(S15P31E101-134 설계 결정 7) */
    @Inject
    lateinit var authSession: AuthSession

    /** 폰 홈 화면 위젯 갱신 요청(ADR-0032 결정 4) */
    @Inject
    lateinit var widgetUpdater: HomeWidgetUpdater

    /** 위젯을 눌러 열었을 때의 목적지. 시작 흐름이 홈에 닿은 뒤 [NyamNavHost]가 한 번 연다(플랜 S15P31E101-448 D10) */
    private val widgetDestination = PendingWidgetDestination()

    override fun onCreate(savedInstanceState: Bundle?) {
        // 꾸기는 라이트 고정이라(결정 8) 상태 표시줄·내비게이션 막대 아이콘을 어둡게 둔다
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        // 구성 변경 뒤 아직 처리하지 않은 목적지만 복원한다. 최근 앱 화면에서 다시 열 때는 이전 위젯 Intent를 재사용하지 않는다.
        widgetDestination.offer(
            WidgetDestination.initialValue(
                savedRoute = savedInstanceState?.getString(PENDING_WIDGET_ROUTE),
                restored = savedInstanceState != null,
                fromHistory = intent?.flags?.and(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0,
                incoming = intent?.getStringExtra(HomeWidgetDestination.EXTRA),
            ),
        )
        // 알림을 눌러 열었으면 그 주 리포트를 연다. 위젯과 같이 복원 때는 저장한 경로만, 최근 앱 화면 진입 때는 무시한다(S15P31E101-461 D11)
        widgetDestination.offerRoute(
            PushDestination.initialRoute(
                savedRoute = savedInstanceState?.getString(PENDING_WIDGET_ROUTE),
                restored = savedInstanceState != null,
                fromHistory = intent?.flags?.and(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0,
                destination = intent?.getStringExtra(PushDestination.EXTRA_DESTINATION),
                weekStartDate = intent?.getStringExtra(PushDestination.EXTRA_WEEK_START_DATE),
            ),
        )
        setContent {
            val authState by authSession.state.collectAsState()
            // 시작 화면을 건너뛴 복원(프로세스 재생성)에서도 토큰이 없으면 로그인으로 가도록 처음 한 번 읽는다
            LaunchedEffect(authSession) { authSession.load() }
            // 로그아웃 정리기는 토큰을 지우기 전에 위젯을 다시 그리므로, 로그아웃 상태가 된 뒤에 한 번 더 그려 안내로 바꾼다(ADR-0032 결정 3)
            LaunchedEffect(authState) { if (authState is AuthState.SignedOut) widgetUpdater.requestUpdate() }
            LaunchedEffect(authState) { if (authState is AuthState.SignedIn) widgetUpdater.resumeAfterSignIn() }
            KkugiTheme {
                // 화면 배경(bg-layer-default)과 기본 글자색(fg-neutral)을 앱 전체에 깐다
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = KkugiTheme.colors.bgLayerDefault,
                    contentColor = KkugiTheme.colors.fgNeutral,
                ) {
                    // 시스템 바 여백은 앱 루트에서 좌우와 아래만 처리한다. 위쪽(상태 표시줄)은 NyamNavHost가 화면마다 준다.
                    // 성장 탭이 상태 표시줄 뒤까지 하늘을 그리기 때문이다. 그 밖의 화면은 이전처럼 시스템 바와 겹치지 않는다.
                    // edge-to-edge는 API 35 이상에서 강제되고 그 아래는 enableEdgeToEdge로 켜지므로, 어느 버전에서도 같은 여백이 생긴다.
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .windowInsetsPadding(
                                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                                ),
                    ) {
                        NyamNavHost(authState = authState, widgetDestination = widgetDestination)
                    }
                }
            }
        }
    }

    /** 앱이 떠 있을 때 위젯이나 주간 리포트 알림을 누르면 같은 화면이 Intent를 받는다(launchMode singleTop) */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        widgetDestination.offer(intent.getStringExtra(HomeWidgetDestination.EXTRA))
        widgetDestination.offerRoute(pushRouteOf(intent))
    }

    private fun pushRouteOf(intent: Intent): String? =
        PushDestination.routeOf(
            destination = intent.getStringExtra(PushDestination.EXTRA_DESTINATION),
            weekStartDate = intent.getStringExtra(PushDestination.EXTRA_WEEK_START_DATE),
        )

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(PENDING_WIDGET_ROUTE, widgetDestination.savedValue)
        super.onSaveInstanceState(outState)
    }

    /** 앱이 화면에서 사라질 때 위젯을 갱신한다. 식사 저장과 운동 변화가 홈 화면에 나왔을 때 반영된다(ADR-0032 결정 4) */
    override fun onStop() {
        super.onStop()
        widgetUpdater.requestUpdate()
    }

    private companion object {
        const val PENDING_WIDGET_ROUTE = "pending_widget_route"
    }
}
