plugins { id("com.android.library") }

android {
    namespace = "com.example.androidmessageapp.feature.chat"
    compileSdk = 37
    buildToolsVersion = "36.0.0"
    defaultConfig { minSdk = 30 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    api(project(":foundation:contracts"))
    api(libs.appcompat)
    api(libs.lifecycle.viewmodel)
    implementation(libs.recyclerview)
    testImplementation(libs.junit)
}
