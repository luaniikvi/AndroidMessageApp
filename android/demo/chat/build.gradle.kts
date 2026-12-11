plugins { id("com.android.application") }

android {
    namespace = "com.example.androidmessageapp.demo.chat"
    compileSdk = 37
    buildToolsVersion = "36.0.0"
    defaultConfig {
        applicationId = "com.example.androidmessageapp.demo.chat"
        minSdk = 30
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
    }
    // Explicit shell preview; production chat acceptance runs on :app.
    sourceSets.getByName("main").manifest.srcFile(rootProject.file("android/app/stubs/chat/AndroidManifest.xml"))
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(project(":app-shell"))
}
