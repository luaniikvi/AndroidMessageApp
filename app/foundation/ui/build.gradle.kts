plugins { id("com.android.library") }
android {
    namespace = "com.example.androidmessageapp.foundation.ui"
    compileSdk = 37
    buildToolsVersion = "36.0.0"
    defaultConfig { minSdk = 30 }
    buildFeatures { viewBinding = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

}
dependencies {
    api(project(":foundation:social"))
    api(libs.lifecycle.viewmodel)
    api("androidx.appcompat:appcompat:1.8.0")
    api("androidx.activity:activity-ktx:1.13.0")
    api("com.google.android.material:material:1.14.0")
    api("androidx.recyclerview:recyclerview:1.4.0")
    api(libs.swiperefreshlayout)
    api(libs.webrtc)
}
