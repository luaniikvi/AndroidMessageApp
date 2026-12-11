plugins {
    alias(libs.plugins.android.application) apply false
    id("com.android.library") version libs.versions.agp.get() apply false
}

layout.buildDirectory.set(layout.projectDirectory.dir("build"))
