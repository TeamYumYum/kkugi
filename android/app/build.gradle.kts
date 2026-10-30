import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.google.services)
}

// 개인 로컬 값(커밋하지 않음). 서버 주소는 :core가, 카카오 앱 키는 여기서 읽는다(S15P31E101-150·133)
val localProperties =
    Properties().apply {
        val file = rootProject.file("local.properties")
        if (file.exists()) file.inputStream().use(::load)
    }
val kakaoNativeAppKey: String = localProperties.getProperty("KAKAO_NATIVE_APP_KEY", "")

// Play 업로드 키(S15P31E101-330). 네 값이 모두 있을 때만 release를 서명하고, 없으면 아래 release 패키징 검사가 막는다. :wear도 같은 키를 쓴다
val releaseSigningKeys = listOf("RELEASE_STORE_FILE", "RELEASE_STORE_PASSWORD", "RELEASE_KEY_ALIAS", "RELEASE_KEY_PASSWORD")
val hasReleaseSigning = releaseSigningKeys.all { localProperties.getProperty(it, "").isNotBlank() }

android {
    namespace = "com.nyamnyam"
    compileSdk = 36

    defaultConfig {
        // Wearable Data Layer는 폰·워치 앱의 applicationId와 서명이 같아야 서로를 찾는다. :wear도 같은 값을 쓴다
        applicationId = "com.kkugi"
        minSdk = 26
        targetSdk = 36
        // 버전은 android/gradle.properties에서 :wear와 함께 정한다. 폰은 1000000 + 빌드 번호다(S15P31E101-330)
        versionCode = 1_000_000 + providers.gradleProperty("kkugi.versionBuild").get().toInt()
        versionName = providers.gradleProperty("kkugi.versionName").get()
        // 카카오 SDK 초기화 키와 카카오계정 로그인 리다이렉트 scheme(kakao{네이티브 앱 키})(S15P31E101-133)
        buildConfigField("String", "KAKAO_NATIVE_APP_KEY", "\"$kakaoNativeAppKey\"")
        manifestPlaceholders["kakaoScheme"] = "kakao$kakaoNativeAppKey"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(localProperties.getProperty("RELEASE_STORE_FILE"))
                storePassword = localProperties.getProperty("RELEASE_STORE_PASSWORD")
                keyAlias = localProperties.getProperty("RELEASE_KEY_ALIAS")
                keyPassword = localProperties.getProperty("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            if (hasReleaseSigning) signingConfig = signingConfigs.getByName("release")
        }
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
        checkDependencies = true
        error += setOf("ContentDescription", "ClickableViewAccessibility", "KeyboardInaccessibleWidget", "LabelFor")
    }

    testOptions {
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

// release APK·AAB를 만들 때만 서버 주소, 로그인 키, 업로드 키를 요구한다. check는 release 단위 테스트도 컴파일하므로 컴파일 단계에서는 막지 않는다.
// 태스크 doFirst는 UP-TO-DATE면 건너뛰어 서명 안 된 AAB가 성공으로 나올 수 있으므로, 실행 그래프가 정해질 때 아무것도 만들기 전에 막는다(S15P31E101-330)
val releaseRequiredKeys = listOf("API_BASE_URL", "KAKAO_NATIVE_APP_KEY", "GOOGLE_WEB_CLIENT_ID") + releaseSigningKeys
val releaseOutputTasks = setOf("packageRelease", "packageReleaseBundle", "signReleaseBundle", "packageReleaseUniversalApk")
gradle.taskGraph.whenReady {
    if (allTasks.any { it.project == project && it.name in releaseOutputTasks }) {
        val missing = releaseRequiredKeys.filter { localProperties.getProperty(it, "").isBlank() }
        check(missing.isEmpty()) { "release 빌드에는 android/local.properties의 ${missing.joinToString()} 값이 필요하다" }
    }
}

ktlint {
    version.set(
        libs.versions.ktlint.cli
            .get(),
    )
}

dependencies {
    // ADR-05: :app은 모든 feature와 :core를 조립한다. 테마는 :designsystem에서 가져온다(ADR-0018)
    implementation(project(":core"))
    implementation(project(":designsystem"))
    implementation(project(":feature:member"))
    implementation(project(":feature:meal"))
    implementation(project(":feature:workout"))
    implementation(project(":feature:coaching"))
    implementation(project(":feature:growth"))
    // ADR-0028: 홈 화면. :app은 홈 탭 경로에 등록하고 촬영·개발 메뉴 이동만 넘긴다
    implementation(project(":feature:home"))
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.navigation.compose)
    // 카카오 SDK 초기화(KakaoSdk.init)와 카카오계정 로그인 리다이렉트 Activity(S15P31E101-133)
    implementation(libs.kakao.sdk.user)
    // WorkManager가 Hilt로 워커를 만들게 한다(ADR-0006, S15P31E101-100)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    // 알림(FCM) 설치 ID·토큰 읽기와 수신(S15P31E101-363, ADR-0030 결정 2·5). Firebase는 :app에만 두고 :core는 PushTokenSource만 안다
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
    implementation(libs.firebase.installations)
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
}

// 의존성 버전을 gradle.lockfile로 고정한다. 의존성을 바꾸면 android/README.md의 --write-locks 명령으로 다시 만든다(S15P31E101-165)
dependencyLocking {
    lockAllConfigurations()
}
