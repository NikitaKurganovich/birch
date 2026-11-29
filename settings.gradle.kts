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
    includeBuild("build-logic")
}

dependencyResolutionManagement {
    // Default PREFER_PROJECT (not FAIL_ON_PROJECT_REPOS): the Kotlin/JS plugin injects
    // its Node.js distribution repo into the root project when webpack tasks run, and
    // a strict mode rejects it as "unknown code". Modules without injected repos still
    // resolve from the settings repositories below.
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
    }
}

rootProject.name = "birch"

include(":birch-core")
include(":birch-test")
include(":birch-interop")
include(":birch-animation")
include(":birch-web")
include(":birch-ios")
include(":birch-compose")
include(":samples:birch:app")

include(":birch-android")
include(":samples:birch:android")
include(":samples:native:android")
include(":birch-raylib")
include(":birch-gtk")
include(":samples:birch:gtk")
include(":samples:birch:raylib")
include(":samples:showcase:interop:shared")
include(":samples:showcase:interop:app")
include(":samples:showcase:interop:android")
include(":samples:showcase:interop:gtk")
include(":samples:showcase:interop:raylib")
include(":samples:showcase:views:app")
include(":samples:showcase:views:android")
include(":samples:showcase:views:gtk")
include(":samples:showcase:views:raylib")
