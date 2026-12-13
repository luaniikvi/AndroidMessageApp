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
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "AndroidMessageApp"
include(":app")

// Every production module lives beside the application module it ships in, so one
// directory holds the whole Android build. The demos are gone: :app hosts the N4
// instrumented tests itself, which is why no separate demo app is needed.
val androidModules = listOf(
    "foundation:contracts", "foundation:ui", "foundation:n4",
    "foundation:network", "foundation:realtime",
    "feature:identity", "feature:device", "feature:conversations", "feature:groups", "feature:polls", "feature:calls", "feature:chat"
)
androidModules.forEach { module ->
    include(":$module")
    project(":$module").projectDir = file("app/${module.replace(':', '/')}")
    require(project(":$module").projectDir.resolve("build.gradle.kts").isFile) {
        "Required Android module :$module is missing build.gradle.kts"
    }
}
listOf("foundation", "feature").forEach { group ->
    project(":$group").projectDir = file("app/$group")
}
include(":app-shell")
project(":app-shell").projectDir = file("app/shell")

require(project(":app-shell").projectDir.resolve("build.gradle.kts").isFile) {
    "Required Android module :app-shell is missing build.gradle.kts"
}
