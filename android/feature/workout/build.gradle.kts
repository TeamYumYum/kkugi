import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ktlint)
}

android {
    namespace = "com.nyamnyam.feature.workout"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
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
    // 운동 그림을 S3 공개 URL에서 받아 그린다. 공개 그림이라 기본 이미지 로더를 쓴다(S15P31E101-265)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    // 종료한 운동 기록의 자동 업로드 워커(S15P31E101-100). 워커 주입은 HiltWorkerFactory다(ADR-0006)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // Compose UI 테스트를 Robolectric으로 JVM에서 돌린다(S15P31E101-197, 작성법은 android/README.md). ui-test-manifest는 테스트가 화면을 띄울 빈 액티비티를 등록한다
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.compose.ui.test.manifest)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.work.testing)
}

// 의존성 버전을 gradle.lockfile로 고정한다. 의존성을 바꾸면 android/README.md의 --write-locks 명령으로 다시 만든다(S15P31E101-165)
dependencyLocking {
    lockAllConfigurations()
}
