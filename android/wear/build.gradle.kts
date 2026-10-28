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
}

// 개인 로컬 값(커밋하지 않음). 워치는 Play 업로드 키만 읽는다
val localProperties =
    Properties().apply {
        val file = rootProject.file("local.properties")
        if (file.exists()) file.inputStream().use(::load)
    }

// Play 업로드 키(S15P31E101-330). Data Layer가 폰 앱을 찾으려면 :app과 같은 키로 서명해야 한다.
// 네 값이 모두 있을 때만 release를 서명하고, 없으면 아래 release 패키징 검사가 막는다
val releaseSigningKeys = listOf("RELEASE_STORE_FILE", "RELEASE_STORE_PASSWORD", "RELEASE_KEY_ALIAS", "RELEASE_KEY_PASSWORD")
val hasReleaseSigning = releaseSigningKeys.all { localProperties.getProperty(it, "").isNotBlank() }

android {
    namespace = "com.nyamnyam.wear"
    compileSdk = 36

    defaultConfig {
        // Wearable Data Layer는 폰·워치 앱의 applicationId와 서명이 같아야 서로를 찾는다(ADR-02 Companion). :app과 같은 값이다
        applicationId = "com.nyamnyam"
        minSdk = 30
        targetSdk = 36
        // 버전은 android/gradle.properties에서 :app과 함께 정한다. 워치는 2000000 + 빌드 번호라 폰과 겹치지 않는다(S15P31E101-330)
        versionCode = 2_000_000 + providers.gradleProperty("kkugi.versionBuild").get().toInt()
        versionName = providers.gradleProperty("kkugi.versionName").get()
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

// release APK·AAB를 만들 때만 업로드 키를 요구한다. check는 release 단위 테스트도 컴파일하므로 컴파일 단계에서는 막지 않는다.
// 태스크 doFirst는 UP-TO-DATE면 건너뛰어 서명 안 된 AAB가 성공으로 나올 수 있으므로, 실행 그래프가 정해질 때 아무것도 만들기 전에 막는다
val releaseOutputTasks = setOf("packageRelease", "packageReleaseBundle", "signReleaseBundle", "packageReleaseUniversalApk")
gradle.taskGraph.whenReady {
    if (allTasks.any { it.project == project && it.name in releaseOutputTasks }) {
        val missing = releaseSigningKeys.filter { localProperties.getProperty(it, "").isBlank() }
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
    // ADR-05: :wear는 :core만 의존한다(:feature:workout의 폰 UI에 의존하지 않는다)
    implementation(project(":core"))
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.wear.compose.foundation)
    implementation(libs.androidx.wear.compose.material3)
    implementation(libs.androidx.wear.compose.navigation)
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

// 의존성 버전을 gradle.lockfile로 고정한다. 의존성을 바꾸면 android/README.md의 --write-locks 명령으로 다시 만든다(S15P31E101-165)
dependencyLocking {
    lockAllConfigurations()
}
