plugins { id("com.android.library") }

android {
    namespace = "com.example.androidmessageapp.foundation.realtime"
    compileSdk = 37
    defaultConfig { minSdk = 30 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    api(project(":foundation:contracts"))
    implementation(libs.socket.io) { exclude(group = "org.json", module = "json") }
    testImplementation(libs.junit)
    testImplementation("org.json:json:20250517")
}
