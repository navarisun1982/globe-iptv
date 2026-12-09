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

rootProject.name = "GlobeIPTV"

include(":app-mobile")
include(":app-tv")

include(":core:model")
include(":core:designsystem")
include(":core:database")
include(":core:parser")
include(":core:metadata")
include(":core:scraper")
include(":core:player")
include(":core:pairing")
include(":core:security")
include(":core:updater")

include(":feature:catalog")
include(":feature:player")
include(":feature:playlists")
include(":feature:settings")
