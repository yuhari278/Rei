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
    ":feature:search",
    ":feature:library",
)
