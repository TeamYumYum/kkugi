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

android {
    namespace = "com.nyamnyam"
    compileSdk = 36

    defaultConfig {
        // Wearable Data Layer는 폰·워치 앱의 applicationId와 서명이 같아야 서로를 찾는다. :wear도 같은 값을 쓴다
        applicationId = "com.nyamnyam"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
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

// release APK·AAB를 만들 때만 서버 주소(android/local.properties의 API_BASE_URL)를 요구한다.
// check는 release 단위 테스트도 컴파일하므로 컴파일 단계에서는 막지 않는다. 값은 :core가 읽는다(S15P31E101-150)
val apiBaseUrlConfigured =
    Properties()
        .apply {
            val file = rootProject.file("local.properties")
            if (file.exists()) file.inputStream().use(::load)
        }.getProperty("API_BASE_URL", "")
        .isNotBlank()
tasks.matching { it.name == "packageRelease" || it.name == "bundleRelease" }.configureEach {
    doFirst {
        check(apiBaseUrlConfigured) { "release 빌드에는 android/local.properties의 API_BASE_URL이 필요하다" }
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
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.navigation.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
}
