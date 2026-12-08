plugins { id("com.android.application") version "9.5.2" }
android {
 namespace = "com.example.member3.demo.identity"
 compileSdk = 37
 defaultConfig {
  applicationId = "com.example.androidmessageapp.demo.identity"
  minSdk = 30; targetSdk = 37
  testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  val endpoint = providers.gradleProperty("identityApiBaseUrl").orElse("").get()
  require(!endpoint.contains('"') && !endpoint.contains('\\') && !endpoint.contains('\n'))
  buildConfigField("String", "API_BASE_URL", "\"$endpoint\"")
 }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_11; targetCompatibility = JavaVersion.VERSION_11 }
 buildFeatures { buildConfig = true }
}
dependencies {
 implementation(project(":feature:identity")); implementation(project(":feature:device"))
 implementation("androidx.appcompat:appcompat:1.8.0")
 implementation("androidx.activity:activity:1.13.0")
 implementation("com.google.android.material:material:1.14.0")
 androidTestImplementation("androidx.test.ext:junit:1.3.0")
 androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
}

layout.buildDirectory.set(file(System.getProperty("java.io.tmpdir") + "/member3-verified-build/demo-identity"))
