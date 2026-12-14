plugins { id("com.android.library") }
android {
 namespace = "com.example.member3.device"
 compileSdk = 37
 defaultConfig { minSdk = 30; testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner" }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_11; targetCompatibility = JavaVersion.VERSION_11 }
 buildFeatures { viewBinding = true }
}
dependencies {
    implementation(project(":feature:chat"))
    implementation(project(":feature:conversations"))
    api(project(":foundation:network"))
    api(project(":foundation:contracts"))
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("com.google.android.material:material:1.14.0")
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
}

layout.buildDirectory.set(layout.projectDirectory.dir("build"))
