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

// All production features and published demos require their tracked implementation.
val androidModules = listOf(
    "foundation:contracts", "foundation:ui", "foundation:n4",
    "foundation:network", "foundation:realtime",
    "feature:identity", "feature:device", "feature:conversations", "feature:calls", "feature:chat",
    "demo:identity", "demo:conversations", "demo:chat"
)
androidModules.forEach { module ->
    include(":$module")
    project(":$module").projectDir = file("android/${module.replace(':', '/')}")
    require(project(":$module").projectDir.resolve("build.gradle.kts").isFile) {
        "Required Android module :$module is missing build.gradle.kts"
    }
}
listOf("foundation", "feature", "demo").forEach { group ->
    project(":$group").projectDir = file("android/$group")
}
include(":app-shell")
project(":app-shell").projectDir = file("android/app")

require(project(":app-shell").projectDir.resolve("build.gradle.kts").isFile) {
    "Required Android module :app-shell is missing build.gradle.kts"
}
