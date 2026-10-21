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
        // 카카오 로그인 SDK(S15P31E101-133). 이 저장소에서는 카카오 SDK만 받는다
        maven {
            url = uri("https://devrepo.kakao.com/nexus/content/groups/public/")
            content { includeGroup("com.kakao.sdk") }
        }
    }
}

rootProject.name = "nyamnyam"

// ADR-05: :app :wear :core :feature:{member,meal,workout,coaching,growth}, 아키텍처 테스트 전용 :konsist-test
// ADR-0018: 폰 전용 공통 UI :designsystem
// ADR-0028: 여러 컨텍스트를 모아 읽기만 하는 홈 화면 :feature:home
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
    ":feature:home",
    ":konsist-test",
)
