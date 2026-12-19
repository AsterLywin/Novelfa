plugins { id("com.android.library"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose") }
android {
    namespace = "com.novelfa.reader.reader"; compileSdk = 35
    defaultConfig { minSdk = 29 }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    testOptions { unitTests { isIncludeAndroidResources = true } }
}
dependencies {
    api(project(":core:domain")); api(project(":core:common")); api(project(":core:data")); api(project(":core:parser")); api(project(":core:ui"))
    val composeBom = platform("androidx.compose:compose-bom:2024.10.00")
    api(composeBom)
    api("androidx.compose.ui:ui"); api("androidx.compose.material3:material3")
    api("androidx.activity:activity-compose:1.9.3")
    api("androidx.navigation:navigation-compose:2.7.7")
    api("io.coil-kt:coil-compose:2.6.0")
}
