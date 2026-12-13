plugins { id("com.android.library") }
android {
    namespace = "com.example.androidmessageapp.shell"
    compileSdk = 37
    buildToolsVersion = "36.0.0"
    defaultConfig { minSdk = 30 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

}
dependencies {
    api(project(":feature:conversations"))
    api(project(":feature:calls"))
    implementation(project(":feature:identity"))
    implementation(project(":feature:device"))
    implementation(project(":feature:chat"))
    implementation(project(":foundation:network"))
    implementation(project(":foundation:realtime"))
}
