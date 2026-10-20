package com.nyamnyam.core.network

import com.nyamnyam.core.BuildConfig

/**
 * 서버 주소. `android/local.properties`의 `API_BASE_URL`이 `BuildConfig`로 들어온다(커밋하지 않는 개인 값).
 * debug에서 값이 없으면 에뮬레이터에서 본 로컬 compose nginx 주소를 쓴다. release는 값이 없으면 APK·AAB 패키징이 실패하고
 * (app/build.gradle.kts), 실행 중에는 [resolveBaseUrl]이 예외를 던진다.
 */
object NetworkConfig {
    /** 에뮬레이터의 10.0.2.2는 개발 PC의 localhost다. compose의 nginx가 80번에서 /api/를 backend로 넘긴다 */
    const val DEBUG_DEFAULT_BASE_URL: String = "http://10.0.2.2/"

    val baseUrl: String
        get() = resolveBaseUrl(configured = BuildConfig.API_BASE_URL, debug = BuildConfig.DEBUG)

    /** 설정값이 있으면 끝에 `/`를 붙여 쓰고, 없으면 debug에서만 기본값을 쓴다. Retrofit은 `/`로 끝나는 주소만 받는다. */
    fun resolveBaseUrl(
        configured: String,
        debug: Boolean,
    ): String {
        val value = configured.trim()
        if (value.isNotEmpty()) return if (value.endsWith("/")) value else "$value/"
        check(debug) { "API_BASE_URL이 없다. android/local.properties에 넣는다" }
        return DEBUG_DEFAULT_BASE_URL
    }
}
