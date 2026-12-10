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
    sourceSets.getByName("test").resources.srcDir(rootProject.file("contracts/fixtures/messaging"))
    sourceSets.getByName("test").resources.srcDir(rootProject.file("contracts/fixtures/domain"))
}

dependencies {
    api(project(":foundation:contracts"))
    implementation(project(":foundation:network"))
    implementation(project(":foundation:realtime"))
    implementation(project(":foundation:n4"))
    api(libs.appcompat)
    api(libs.lifecycle.viewmodel)
    implementation(libs.recyclerview)
    testImplementation(libs.junit)
    testImplementation("org.json:json:20250517")
}
