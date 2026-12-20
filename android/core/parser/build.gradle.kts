plugins { id("com.android.library"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.novelfa.reader.parser"; compileSdk = 35
    defaultConfig { minSdk = 29 }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    
    testOptions { unitTests { isIncludeAndroidResources = true } }
}
dependencies {
    implementation(project(":core:domain")); implementation(project(":core:common"))
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // pdfium AAR carries libpdfium.so used by the native bridges at runtime
    implementation("com.github.mhiew:pdfium-android:1.9.2")
    // 7z/CB7 + TAR/CBT comic containers (Commons Compress Apache-2.0;
    // XZ public-domain, the LZMA2 backend SevenZFile needs)
    implementation("org.apache.commons:commons-compress:1.27.1")
    implementation("org.tukaani:xz:1.9")
    implementation("com.vladsch.flexmark:flexmark:0.64.8")
    implementation("com.vladsch.flexmark:flexmark-ext-tables:0.64.8")
    implementation("com.vladsch.flexmark:flexmark-ext-footnotes:0.64.8")
    implementation("com.vladsch.flexmark:flexmark-ext-gfm-strikethrough:0.64.8")
    implementation("com.vladsch.flexmark:flexmark-ext-gfm-tasklist:0.64.8")
    implementation("com.vladsch.flexmark:flexmark-ext-autolink:0.64.8")
    implementation("com.vladsch.flexmark:flexmark-ext-definition:0.64.8")
    implementation("com.vladsch.flexmark:flexmark-ext-superscript:0.64.8")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation(testFixtures(project(":core:domain")))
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
