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

rootProject.name = "FreeListening"

// 已落地骨架模块
include(":app")
include(":domain")
include(":core:common")
include(":core:network")
include(":core:ui")
include(":core:database")
include(":core:player")
include(":data")
include(":feature:home")
include(":feature:library")
include(":feature:discover")
include(":feature:profile")
include(":feature:player")

// 规划中模块（见 docs/FreeListen-技术设计文档.md 第二章，按迭代逐步启用）
// include(":core:datastore")
// include(":core:sync")
// include(":feature:library")
// include(":feature:podcast")
// include(":feature:audiobook")
// include(":feature:sources")
// include(":feature:player")
// include(":feature:downloads")
// include(":feature:settings")
