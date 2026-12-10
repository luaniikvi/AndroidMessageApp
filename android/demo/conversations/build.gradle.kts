plugins { id("com.android.application") }
android {
    namespace = "com.example.androidmessageapp.demo.conversations"
    compileSdk = 37
    buildToolsVersion = "36.0.0"
    defaultConfig {
        applicationId = "com.example.androidmessageapp.demo.conversations"
        minSdk = 30
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    sourceSets.getByName("main").apply {
        java.srcDir(rootProject.file("app/src/debug/java/com/example/androidmessageapp/feature/n4"))
        assets.srcDir(rootProject.file("app/src/debug/assets"))
        res.srcDir(rootProject.file("app/src/debug/res"))
    }
    sourceSets.getByName("androidTest").java.apply {
        srcDir(rootProject.file("app/src/androidTest/java/com/example/androidmessageapp/n4"))
    }
}
dependencies {
    implementation(project(":app-shell"))
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
}
