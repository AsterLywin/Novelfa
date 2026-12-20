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
    implementation(project(":core:domain")); implementation(project(":core:common")); implementation(project(":core:data")); implementation(project(":core:parser")); implementation(project(":core:ui"))
    val composeBom = platform("androidx.compose:compose-bom:2024.10.00")
    api(composeBom)
    api("androidx.compose.ui:ui"); api("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.navigation:navigation-compose:2.7.7")
    implementation("io.coil-kt:coil-compose:2.6.0")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.github.mhiew:pdfium-android:1.9.2")
    implementation("net.lingala.zip4j:zip4j:2.11.5")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
}

// Robolectric fetches its android-all jars at test runtime with its
// own HTTP client; forward the repo URL into the test JVM (same
// block as :app — on the VM ~/.gradle/gradle.properties points it
// at the local mirror, anywhere else it defaults to Maven Central).
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    systemProperty(
        "robolectric.dependency.repo.url",
        System.getProperty(
            "robolectric.dependency.repo.url",
            "https://repo.maven.apache.org/maven2"
        )
    )
}
