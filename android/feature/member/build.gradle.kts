import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ktlint)
}

// 소셜 로그인 키(S15P31E101-133). 커밋하지 않는 android/local.properties에서 읽는다. 비어 있으면 debug는 버튼을 누를 때 안내한다
val localProperties =
    Properties().apply {
        val file = rootProject.file("local.properties")
        if (file.exists()) file.inputStream().use(::load)
    }
val googleWebClientId: String = localProperties.getProperty("GOOGLE_WEB_CLIENT_ID", "")
val kakaoConfigured: Boolean = localProperties.getProperty("KAKAO_NATIVE_APP_KEY", "").isNotBlank()

android {
    namespace = "com.nyamnyam.feature.member"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
        // 구글 ID 토큰의 aud가 되는 웹 클라이언트 ID. 서버의 GOOGLE_OAUTH_CLIENT_ID와 같은 값이다(docs/design/auth.md 7장)
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"$googleWebClientId\"")
        // 카카오 SDK는 :app이 네이티브 앱 키로 초기화한다. 여기서는 키가 있는지만 안다
        buildConfigField("boolean", "KAKAO_CONFIGURED", "$kakaoConfigured")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        abortOnError = true
        error += setOf("ContentDescription", "ClickableViewAccessibility", "KeyboardInaccessibleWidget", "LabelFor")
    }

    testOptions {
        // Robolectric이 병합된 매니페스트와 리소스를 읽게 한다(S15P31E101-197)
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.testLogging {
                events("failed")
                exceptionFormat = TestExceptionFormat.FULL
            }
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

ktlint {
    version.set(
        libs.versions.ktlint.cli
            .get(),
    )
}

dependencies {
    // ADR-05: feature는 :core에 의존한다(feature 간 의존 금지, 화면 이동은 :app)
    // ADR-0018: 폰 공통 UI는 :designsystem에서 가져온다
    implementation(project(":core"))
    implementation(project(":designsystem"))
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    // 시스템 뒤로 가기(BackHandler)를 feature 화면이 직접 받는다(S15P31E101-160)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)
    // 소셜 로그인 SDK(S15P31E101-133)
    implementation(libs.kakao.sdk.user)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    // Compose UI 테스트를 Robolectric으로 JVM에서 돌린다(S15P31E101-197, 작성법은 android/README.md). ui-test-manifest는 테스트가 화면을 띄울 빈 액티비티를 등록한다
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.compose.ui.test.manifest)
    testImplementation(libs.robolectric)
}

// 의존성 버전을 gradle.lockfile로 고정한다. 의존성을 바꾸면 android/README.md의 --write-locks 명령으로 다시 만든다(S15P31E101-165)
dependencyLocking {
    lockAllConfigurations()
}
