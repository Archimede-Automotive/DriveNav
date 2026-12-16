plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose") }
android {
 namespace = "com.archimede.drivenav"
 compileSdk = 35
 defaultConfig {
  applicationId = "com.archimede.drivenav"
  minSdk = 26
  targetSdk = 35
  versionCode = 34
  versionName = "0.3.26"
 }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget = "17" }
 buildFeatures { compose = true }
}
dependencies {
 implementation(platform("androidx.compose:compose-bom:2024.12.01"))
 implementation("androidx.compose.ui:ui")
 implementation("androidx.compose.foundation:foundation")
 implementation("androidx.compose.material3:material3")
 implementation("androidx.activity:activity-compose:1.9.3")
 implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
 implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
 implementation("org.maplibre.gl:android-sdk:11.11.0")
 implementation(files("libs/brouter-core-pinned.jar"))
 testImplementation("junit:junit:4.13.2")
 testImplementation("org.xerial:sqlite-jdbc:3.46.1.0")
}
