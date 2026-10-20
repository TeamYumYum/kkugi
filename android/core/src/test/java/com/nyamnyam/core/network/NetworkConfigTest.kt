package com.nyamnyam.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** 서버 주소 결정. `android/local.properties`의 값이 없을 때 debug만 기본값을 쓴다. */
class NetworkConfigTest {
    @Test
    fun debugDefaultBaseUrl() {
        assertEquals("http://10.0.2.2/", NetworkConfig.resolveBaseUrl(configured = "", debug = true))
    }

    @Test
    fun configuredValueGetsTrailingSlash() {
        assertEquals("http://192.168.0.10:8080/", NetworkConfig.resolveBaseUrl(configured = " http://192.168.0.10:8080 ", debug = false))
    }

    @Test
    fun releaseWithoutValueFails() {
        assertThrows(IllegalStateException::class.java) { NetworkConfig.resolveBaseUrl(configured = "", debug = false) }
    }
}
