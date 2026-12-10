// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    id("com.android.library") version libs.versions.agp.get() apply false
}

// Baseline build configuration only: never create/edit another owner's source,
// manifest or build file. Their own build file replaces this fallback automatically.
val externalLibraries = listOf(":foundation:network", ":foundation:realtime", ":feature:identity", ":feature:device", ":feature:chat")
val externalDemos = listOf(":demo:identity", ":demo:chat")
configure(subprojects.filter { it.path in externalLibraries + externalDemos }) {
    if (!file("build.gradle.kts").exists() && !file("build.gradle").exists()) {
        val demo = path in externalDemos
        apply(plugin = if (demo) "com.android.application" else "com.android.library")
        if (demo) {
            extensions.configure<com.android.build.api.dsl.ApplicationExtension> {
                namespace = "com.example.androidmessageapp.demo.${project.name}"
                compileSdk = 37
                buildToolsVersion = "36.0.0"
                defaultConfig {
                    applicationId = "com.example.androidmessageapp.demo.${project.name}"
                    minSdk = 30
                    targetSdk = 37
                    versionCode = 1
                    versionName = "1.0"
                }
                sourceSets.getByName("main").manifest.srcFile(rootProject.file("android/app/stubs/${project.name}/AndroidManifest.xml"))
                compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_11
                    targetCompatibility = JavaVersion.VERSION_11
                }
            }
            dependencies.add("implementation", dependencies.project(mapOf("path" to ":app-shell")))
        } else {
            extensions.configure<com.android.build.api.dsl.LibraryExtension> {
                namespace = "com.example.androidmessageapp.${project.path.drop(1).replace(':', '.')}"
                compileSdk = 37
                buildToolsVersion = "36.0.0"
                defaultConfig { minSdk = 30 }
                compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_11
                    targetCompatibility = JavaVersion.VERSION_11
                }
            }
            dependencies.add("api", dependencies.project(mapOf("path" to ":foundation:contracts")))
        }
    }
}
