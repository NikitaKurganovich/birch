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
include(":birch-animation")
include(":birch-web")
include(":birch-ios")
include(":samples")

if (providers.gradleProperty("birch.android.enabled").get() == "true") {
    include(":birch-android")
    include(":example-android")
}

if (providers.gradleProperty("birch.raylib.enabled").get() == "true") {
    include(":birch-raylib")
}
