plugins { id("com.android.library") }
android {
 namespace = "com.example.member3.identity"
 compileSdk = 37
 defaultConfig {
     minSdk = 30; testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
     testInstrumentationRunnerArguments["notAnnotation"] = "com.example.member3.network.LiveBackendOnly"
 }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_11; targetCompatibility = JavaVersion.VERSION_11 }
 buildFeatures { viewBinding = true }
}
dependencies {
    api(project(":foundation:network"))
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("com.google.android.material:material:1.14.0")
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
}

layout.buildDirectory.set(file(System.getProperty("java.io.tmpdir") + "/member3-verified-build/feature-identity"))
