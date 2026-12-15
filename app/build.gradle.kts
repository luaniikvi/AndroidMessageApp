plugins {
    alias(libs.plugins.android.application)
}

fun quotedBuildConfigString(value: String): String {
    for (character in value) {
        require(character != '"' && character != '\\' && !character.isISOControl())
    }
    return "\"$value\""
}

val appApiBaseUrl = providers.gradleProperty("appApiBaseUrl").orElse("")
val validateReleaseEndpoint = tasks.register("validateReleaseEndpoint") {
    inputs.property("endpoint", appApiBaseUrl)
    doLast {
        require(inputs.properties["endpoint"] == "https://luaniikvi.online/api/v1/") {
            "Release requires appApiBaseUrl=https://luaniikvi.online/api/v1/"
        }
    }
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach {
    dependsOn(validateReleaseEndpoint)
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
        // Version 2 ships FCM push and the transactional push outbox. Bump both
        // fields for every artifact handed out: REL-02/REL-03 track them.
        versionCode = 2
        versionName = "1.1"
        buildConfigField("String", "API_BASE_URL", quotedBuildConfigString(appApiBaseUrl.get()))
        val pushMode = providers.gradleProperty("appPushProvider").orElse("disabled").get()
        require(pushMode in listOf("disabled", "fcm")) { "Invalid appPushProvider" }
        buildConfigField("boolean", "FCM_ENABLED", (pushMode == "fcm").toString())
        val pushFields = listOf(
            "appFcmApplicationId" to "FCM_APPLICATION_ID",
            "appFcmApiKey" to "FCM_API_KEY",
            "appFcmProjectId" to "FCM_PROJECT_ID",
            "appFcmSenderId" to "FCM_SENDER_ID"
        )
        for ((property, field) in pushFields) {
            val value = providers.gradleProperty(property).orElse("").get()
            require(pushMode != "fcm" || value.isNotBlank()) { "FCM requires $property" }
            require(pushMode != "disabled" || value.isEmpty()) { "FCM configuration requires appPushProvider=fcm" }
            buildConfigField("String", field, quotedBuildConfigString(value))
        }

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
                // R8 repackaging flattens everything in scope into one package. Kotlin's
                // stdlib has package-private classes (e.g. kotlin.sequences.d) that are
                // extended from sibling classes in the same package; moving the subclass
                // out of that package makes the superclass inaccessible at runtime and
                // throws IllegalAccessError (seen as "Class kotlin.sequences.d extended by
                // class kz is inaccessible" on RecyclerView.setAdapter(null) in
                // ChatSurface.close). Keep kotlin.** out of scope so repackaging cannot
                // break those package-private links.
                packageScope = setOf("androidx.**", "kotlinx.**")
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
    // Receiver/token lifecycle requires the provider SDK; no Google Services config file is packaged.
    implementation("com.google.firebase:firebase-messaging:26.0.3")
    implementation(project(":app-shell"))
    implementation(project(":feature:chat"))
    implementation(project(":feature:identity"))
    implementation(project(":feature:device"))
    implementation(project(":foundation:network"))
    // N4: declared directly; SDK, Java and existing dependencies are unchanged.
    implementation(libs.lifecycle.livedata)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.swiperefreshlayout)
    implementation(libs.webrtc)
    testImplementation(libs.json)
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
    testImplementation(libs.arch.core.testing)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(project(":feature:device"))
    androidTestImplementation(project(":feature:identity"))
    annotationProcessor(libs.room.compiler)
}
