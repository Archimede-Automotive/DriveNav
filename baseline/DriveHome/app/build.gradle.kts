plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose") }
val mapsKey = providers.environmentVariable("DRIVEHOME_MAPS_API_KEY").orElse("").get().trim()
require(mapsKey.isEmpty() || mapsKey.matches(Regex("[A-Za-z0-9_-]{20,100}"))) { "Invalid Maps API key format" }
android {
 namespace = "com.archimede.drivehome"
 compileSdk = 35
 defaultConfig { applicationId = "com.archimede.drivehome"; minSdk = 26; targetSdk = 35; versionCode = 27; versionName = "0.4.14.2.6"; manifestPlaceholders["MAPS_API_KEY"] = mapsKey.ifEmpty { "UNCONFIGURED" }; buildConfigField("boolean","GOOGLE_MAPS_CONFIGURED",mapsKey.isNotEmpty().toString()) }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget = "17" }
 buildFeatures { compose = true; buildConfig = true }
}
dependencies {
 implementation(files("libs/brouter-core-pinned.jar"))
 implementation(platform("androidx.compose:compose-bom:2024.12.01"))
 implementation("androidx.compose.ui:ui")
 implementation("androidx.compose.foundation:foundation")
 implementation("androidx.compose.material3:material3")
 implementation("androidx.activity:activity-compose:1.9.3")
 implementation("androidx.media3:media3-session:1.5.1")
 implementation("org.maplibre.gl:android-sdk:11.11.0")
 implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
 implementation("com.google.android.gms:play-services-location:21.3.0")
 implementation("com.google.android.gms:play-services-maps:19.2.0")
 testImplementation("junit:junit:4.13.2")
}
