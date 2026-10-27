import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

// ADR-05: 단일 :core — 모델·네트워크(Retrofit, ADR-09 생성 DTO)·Room(ADR-03: Workout 테이블만)·디자인 토큰·Data Layer 계약.
// 폰(:app·feature)과 워치(:wear)가 함께 쓰므로 폰 UI 라이브러리(Material 3)는 두지 않는다
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.openapi.generator)
    alias(libs.plugins.room)
}

// Room 스키마 이력. 버전마다 JSON을 core/schemas/에 남기고 커밋한다. 다음 버전의 마이그레이션 검증이 이 파일을 읽는다(S15P31E101-164)
room {
    schemaDirectory("$projectDir/schemas")
}

// 개인 로컬 값(커밋하지 않음). 서버 주소 API_BASE_URL을 읽는다. 없으면 debug는 NetworkConfig의 기본값을 쓴다
val localProperties =
    Properties().apply {
        val file = rootProject.file("local.properties")
        if (file.exists()) file.inputStream().use(::load)
    }
val apiBaseUrl: String = localProperties.getProperty("API_BASE_URL", "")

// ADR-09: contracts/openapi.json에서 DTO만 빌드 때 생성한다. 생성물은 build/에 있고 커밋하지 않는다(S15P31E101-150 Q1)
val openApiOutputDir = layout.buildDirectory.dir("generated/openapi")

openApiGenerate {
    generatorName.set("kotlin")
    // Windows 경로(C:\...)는 그대로 넘기면 URI로 읽지 못하므로 file: URI로 넘긴다
    inputSpec.set(
        rootProject.layout.projectDirectory
            .file("../contracts/openapi.json")
            .asFile
            .toURI()
            .toString(),
    )
    outputDir.set(openApiOutputDir.map { it.asFile.path })
    // 계약에서 빠지거나 이름이 바뀐 스키마의 옛 DTO가 남아 컴파일되지 않게 매번 비우고 만든다
    cleanupOutput.set(true)
    packageName.set("com.nyamnyam.core.network.generated")
    modelPackage.set("com.nyamnyam.core.network.generated.model")
    globalProperties.set(mapOf("models" to "", "modelDocs" to "false", "modelTests" to "false"))
    configOptions.set(
        mapOf(
            "library" to "jvm-retrofit2",
            "serializationLibrary" to "kotlinx_serialization",
            "dateLibrary" to "string",
            "enumPropertyNaming" to "UPPERCASE",
            "sourceFolder" to "src/main/kotlin",
        ),
    )
}

android {
    namespace = "com.nyamnyam.core"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
        buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
    }

    buildFeatures {
        buildConfig = true
    }

    sourceSets {
        getByName("main").java.srcDir(openApiOutputDir.map { it.dir("src/main/kotlin") })
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = true
    }

    // Room 테스트가 Robolectric에서 스키마 JSON을 assets로 읽는다(MigrationTestHelper, S15P31E101-112)
    sourceSets.getByName("test").assets.srcDir("$projectDir/schemas")

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.testLogging {
                events("failed")
                exceptionFormat = TestExceptionFormat.FULL
            }
        }
    }
}

// 컴파일·린트 전에 DTO를 만든다. ktlint는 생성 폴더를 걸러 내지만 소스 세트에 들어 있어 순서를 알려야 한다
tasks.named("preBuild") { dependsOn(tasks.named("openApiGenerate")) }
tasks.matching { it.name.startsWith("runKtlint") || it.name.startsWith("ktlint") }.configureEach {
    dependsOn(tasks.named("openApiGenerate"))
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
    // 생성 DTO는 손으로 고치지 않으므로 형식 검사에서 뺀다(android/core AGENTS.md 3장)
    filter {
        exclude { it.file.path.contains("generated") }
    }
}

dependencies {
    // feature가 Retrofit·Room을 직접 쓰는 것은 컨벤션 테스트(viewmodel-repository-only·feature-no-room)가 막는다
    api(libs.retrofit)
    api(libs.kotlinx.serialization.json)
    implementation(libs.retrofit.converter.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging.interceptor)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.tink.android)
    api(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    // Room DAO·마이그레이션을 JVM에서 검사한다(S15P31E101-112)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.room.testing)
}

// 의존성 버전을 gradle.lockfile로 고정한다. 의존성을 바꾸면 android/README.md의 --write-locks 명령으로 다시 만든다(S15P31E101-165)
dependencyLocking {
    lockAllConfigurations()
}
