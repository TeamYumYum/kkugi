package com.nyamnyam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 앱 루트는 상태 표시줄 여백을 주지 않는다. 화면마다 `screen(...)`으로 등록해야 위쪽 여백이 생긴다(S15P31E101-696).
 * 스캐폴드가 출력하는 `composable(` 조각을 그대로 붙이면 새 화면이 상태 표시줄 밑으로 들어가므로, 등록 코드를 읽어 막는다.
 */
class NavHostStatusBarTest {
    @Test
    fun onlyHomeAndGrowthTabsSkipStatusBarPadding() {
        // 테스트는 모듈 폴더(android/app)에서 돈다. 파일을 못 찾으면 건너뛰지 않고 실패한다
        val source = File("src/main/java/com/nyamnyam/NyamNavHost.kt")
        assertTrue("NyamNavHost.kt를 찾지 못했다: ${source.absolutePath}", source.isFile)
        val calls =
            Regex("""\bcomposable\(([^)]{0,40})""")
                .findAll(source.readText())
                .map { it.groupValues[1].trim() }
                .toList()
        // 하나는 screen() 안의 등록, 나머지는 상태 표시줄 뒤까지 그리는 홈과 성장 탭이다
        assertEquals(
            "composable(로 직접 등록한 화면이 있다. 상태 표시줄 여백을 받으려면 screen(으로 등록한다: $calls",
            listOf("route = route, arguments = arguments", "route = \"home\"", "route = \"growth-home\""),
            calls,
        )
    }
}
