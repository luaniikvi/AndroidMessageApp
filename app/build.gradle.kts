plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.example.androidmessageapp"
    buildToolsVersion = "36.0.0"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.androidmessageapp"
        minSdk = 30
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
        val endpoint = providers.gradleProperty("appApiBaseUrl").orElse("").get()
        require(endpoint.none { it == '"' || it == '\\' || it.isISOControl() })
        buildConfigField("String", "API_BASE_URL", "\"$endpoint\"")

        testInstrumentationRunnerArguments["notAnnotation"] = "com.example.androidmessageapp.shell.LiveMainOnly"
        testInstrumentationRunner = providers.gradleProperty("chatHostRunner").orElse(
            "androidx.test.runner.AndroidJUnitRunner").get()
        javaCompileOptions {
            annotationProcessorOptions {
                arguments += mapOf("room.schemaLocation" to "$projectDir/schemas")
            }
        }
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    dataBinding {
        enable = true
    }
    buildFeatures {
        viewBinding = true
        buildConfig = true
    }
    sourceSets.getByName("test").resources.srcDir("src/debug/assets")
    sourceSets.getByName("androidTest").assets.srcDir("schemas")
    // Isolated Application fixture; opt in without replacing the production app in normal tests.
    if (providers.gradleProperty("chatHostRunner").isPresent) {
        sourceSets.getByName("androidTest").java.srcDir("src/chatHostTest/java")
    }
    testOptions { animationsDisabled = true }

}

dependencies {
    implementation(project(":app-shell"))
    implementation(project(":feature:chat"))
    implementation(project(":feature:identity"))
    implementation(project(":feature:device"))
    implementation(project(":foundation:network"))
    // N4: declared directly; SDK, Java and existing dependencies are unchanged.
    implementation(libs.lifecycle.livedata)
    implementation(libs.lifecycle.viewmodel)
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.2.0")
    implementation("io.github.webrtc-sdk:android:150.7871.09")
    testImplementation("org.json:json:20250517")
    debugImplementation(libs.socket.io) {
        exclude(group = "org.json", module = "json")
    }
    implementation(libs.activity.ktx)
    implementation(libs.appcompat)
    implementation(libs.constraintlayout)
    implementation(libs.material)
    implementation(libs.recyclerview)
    implementation(libs.room.runtime)
    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(project(":feature:device"))
    androidTestImplementation(project(":feature:identity"))
    annotationProcessor(libs.org.projectlombok.lombok)
    annotationProcessor(libs.room.compiler)
    compileOnly(libs.lombok)
}
