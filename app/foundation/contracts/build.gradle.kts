plugins { id("com.android.library") }
android {
    namespace = "com.example.androidmessageapp.foundation.contracts"
    compileSdk = 37
    buildToolsVersion = "36.0.0"
    defaultConfig { minSdk = 30 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

}
dependencies {
    api(libs.lifecycle.livedata)
    api(libs.lifecycle.viewmodel)
}
