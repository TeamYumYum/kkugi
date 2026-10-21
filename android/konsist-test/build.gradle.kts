import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// 아키텍처 테스트 전용 JVM 모듈. 생산 코드는 없고 ai-dev-harness android-konsist 프로필의 컨벤션 테스트만 둔다.
// src/test/kotlin/com/nyamnyam/의 테스트 파일은 키트가 관리한다(harness check가 드리프트를 본다). 손으로 고치지 않는다
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.ktlint)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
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

tasks.test {
    // Konsist는 다른 모듈의 소스를 읽지만 Gradle 입력이 아니다. 항상 다시 실행해야 위반을 넣었을 때 건너뛰지 않는다
    outputs.upToDateWhen { false }
    testLogging {
        events("failed")
        exceptionFormat = TestExceptionFormat.FULL
    }
}

dependencies {
    testImplementation(libs.konsist)
    testImplementation(libs.junit)
}

// 의존성 버전을 gradle.lockfile로 고정한다. 의존성을 바꾸면 android/README.md의 --write-locks 명령으로 다시 만든다(S15P31E101-165)
dependencyLocking {
    lockAllConfigurations()
}
