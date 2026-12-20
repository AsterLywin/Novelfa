plugins { id("com.android.library"); id("org.jetbrains.kotlin.android"); id("com.google.devtools.ksp") }
android {
    namespace = "com.novelfa.reader.data"; compileSdk = 35
    defaultConfig { minSdk = 29 }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    
    testOptions { unitTests { isIncludeAndroidResources = true } }
}
dependencies {
    implementation(project(":core:domain")); implementation(project(":core:common")); implementation(project(":core:parser"))
    api("androidx.room:room-runtime:2.6.1"); ksp("androidx.room:room-compiler:2.6.1"); implementation("androidx.room:room-ktx:2.6.1")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.github.mhiew:pdfium-android:1.9.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation(testFixtures(project(":core:domain")))
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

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
