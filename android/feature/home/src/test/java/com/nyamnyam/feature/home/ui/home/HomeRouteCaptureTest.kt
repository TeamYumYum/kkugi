package com.nyamnyam.feature.home.ui.home

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.home.data.FakeHomeRepository
import com.nyamnyam.feature.home.ui.notification.FakeNotificationRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HomeRouteCaptureTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun shellCaptureUsesOfflineGuardAndShowsReason() {
        var action: (() -> Unit)? = null
        var available = true
        var navigations = 0
        val repository = FakeHomeRepository(error = ApiException(status = null, code = ApiException.NETWORK))
        compose.setContent {
            val viewModel = remember { HomeViewModel(repository, FakeNotificationRepository()) }
            HomeRoute(
                onCapture = { navigations++ },
                onOpenDevMenu = null,
                viewModel = viewModel,
                onCaptureActionChanged = { callback, enabled ->
                    action = callback
                    available = enabled
                },
            )
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertFalse(available)
            requireNotNull(action).invoke()
        }
        compose.onNodeWithText(HomeTexts.CAPTURE_OFFLINE_REASON).assertIsDisplayed()
        assertEquals(0, navigations)
    }

    @Test
    fun shellCaptureNavigatesOnlineAndUnregistersOnDispose() {
        var action: (() -> Unit)? = null
        var available = false
        var navigations = 0
        val visible = mutableStateOf(true)
        compose.setContent {
            val viewModel = remember { HomeViewModel(FakeHomeRepository(), FakeNotificationRepository()) }
            if (visible.value) {
                HomeRoute(
                    onCapture = { navigations++ },
                    onOpenDevMenu = null,
                    viewModel = viewModel,
                    onCaptureActionChanged = { callback, enabled ->
                        action = callback
                        available = enabled
                    },
                )
            }
        }
        compose.runOnIdle {
            assertTrue(available)
            requireNotNull(action).invoke()
        }
        compose.runOnIdle {
            assertEquals(1, navigations)
            visible.value = false
        }
        compose.runOnIdle { assertNull(action) }
    }
}
