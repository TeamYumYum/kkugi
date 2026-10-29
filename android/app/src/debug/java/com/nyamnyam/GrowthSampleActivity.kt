package com.nyamnyam

import android.content.Intent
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.growth.ui.sample.GrowthSampleScreen

/** S15P31E101-304. 실제 로그인 그래프와 저장소를 사용하지 않는 debug 전용 화면 조립. */
class GrowthSampleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent {
            KkugiTheme {
                Surface(color = KkugiTheme.colors.bgLayerDefault, contentColor = KkugiTheme.colors.fgNeutral) {
                    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                        GrowthSampleScreen(onBack = { finish() })
                    }
                }
            }
        }
    }
}

@Composable
internal fun growthSampleLauncher(): () -> Unit {
    val context = LocalContext.current
    return remember(context) { { context.startActivity(Intent(context, GrowthSampleActivity::class.java)) } }
}
