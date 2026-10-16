pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "nyamnyam"

// ADR-05: :app :wear :core :feature:{member,meal,workout,coaching,growth}, 아키텍처 테스트 전용 :konsist-test
// ADR-0018: 폰 전용 공통 UI :designsystem
include(
    ":app",
    ":wear",
    ":core",
    ":designsystem",
    ":feature:member",
    ":feature:meal",
    ":feature:workout",
    ":feature:coaching",
    ":feature:growth",
    ":konsist-test",
)
