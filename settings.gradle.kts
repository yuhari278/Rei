pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // NewPipe Extractor is published only through JitPack.
        maven("https://jitpack.io") {
            content { includeGroupByRegex("com\\.github\\..*") }
        }
    }
}

rootProject.name = "Tunebox"

include(
    ":app",
    ":core:model",
    ":core:innertube",
    ":core:stream",
    ":core:data",
    ":core:player",
    ":core:ui",
    ":feature:home",
    ":feature:collection",
    ":feature:artist",
    ":feature:search",
    ":feature:library",
    ":feature:nowplaying",
    ":feature:settings",
    ":tools:spike",
    ":baselineprofile",
)
