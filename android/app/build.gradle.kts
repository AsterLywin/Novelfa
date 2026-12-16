plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("com.google.devtools.ksp"); id("org.jetbrains.kotlin.plugin.compose") }

// Release signing (docs/PLAY-RELEASE.md §3): the keystore is NEVER committed.
// Configure it via environment variables or ~/.gradle/gradle.properties:
//   NOVELFA_KEYSTORE_PATH / novelfa.keystore.path         -> path to the .jks / .keystore file
//   NOVELFA_KEYSTORE_PASSWORD / novelfa.keystore.password -> keystore password
//   NOVELFA_KEY_ALIAS / novelfa.key.alias                 -> key alias
//   NOVELFA_KEY_PASSWORD / novelfa.key.password            -> key password
// Without a keystore, :app:assembleRelease keeps emitting app-release-unsigned.apk
// (which Android refuses to install — it must be signed before sideloading).
val releaseKeystorePath: String? =
    System.getenv("NOVELFA_KEYSTORE_PATH") ?: findProperty("novelfa.keystore.path") as String?
val releaseKeystorePassword: String? =
    System.getenv("NOVELFA_KEYSTORE_PASSWORD") ?: findProperty("novelfa.keystore.password") as String?
val releaseKeyAlias: String? =
    System.getenv("NOVELFA_KEY_ALIAS") ?: findProperty("novelfa.key.alias") as String?
val releaseKeyPassword: String? =
    System.getenv("NOVELFA_KEY_PASSWORD") ?: findProperty("novelfa.key.password") as String?

android {
    namespace = "com.novelfa.reader"
    compileSdk = 35
    // NOTE: the AVIF engine ships PREBUILT — no NDK or CMake is
    // needed to build this project. The .so files live in
    // src/main/jniLibs/<abi>/ and are packaged automatically
    // (filtered by the ndk abiFilters in defaultConfig). The C
    // sources in src/main/cpp are the source of truth; a rebuild
    // on a machine with NDK 28.2.13676358 replaces the .so files.
    // Size (2026-11-04): keep only the app's UI locales — library
    // resources for every other locale are dropped from the APK.
    // The unqualified values/ defaults are always kept.
    defaultConfig { applicationId = "com.novelfa.reader"; minSdk = 29; targetSdk = 35; versionCode = 21; versionName = "1.0.0.3"; testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"; resourceConfigurations += "en"; resourceConfigurations += "fa"; ndk { abiFilters += "arm64-v8a"; abiFilters += "armeabi-v7a" } }
    if (releaseKeystorePath != null) {
        signingConfigs {
            create("release") {
                storeFile = file(releaseKeystorePath)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }
    // Size (2026-11-04): shrinkResources needs minify (on above) and
    // drops unused library resources from the release APK. Safe here:
    // no getIdentifier/dynamic resource lookup exists in the app, so
    // every kept resource is referenced statically from code or XML.
    buildTypes { release { isMinifyEnabled = true; isShrinkResources = true; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro"); if (releaseKeystorePath != null) { signingConfig = signingConfigs.getByName("release") } } }
    // Beta installs side by side with the official release
    // (separate applicationId = separate data), so testing a
    // beta never touches the release library.
    flavorDimensions += "channel"
    productFlavors {
        create("stable") { dimension = "channel" }
        create("beta") {
            dimension = "channel"
            applicationIdSuffix = ".beta"
            versionNameSuffix = "-beta"
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    // Robolectric (standing rule, 2026-11-25): unit tests run the
    // real app under a simulated Android, so resources must resolve.
    testOptions { unitTests { isIncludeAndroidResources = true } }
    // AVIF engine: prebuilt .so files in src/main/jniLibs are
    // packaged automatically. If the .so files are absent, the
    // Kotlin code degrades gracefully (AVIF pages fail,
    // everything else works).
}
dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.00")
    implementation(composeBom); androidTestImplementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.navigation:navigation-compose:2.7.7")
    implementation("androidx.room:room-runtime:2.6.1"); ksp("androidx.room:room-compiler:2.6.1"); implementation("androidx.room:room-ktx:2.6.1")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("io.coil-kt:coil-compose:2.6.0")
    implementation("net.lingala.zip4j:zip4j:2.11.5")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // PDFium engine (rendering via PdfiumCore, text via the
    // libnovelfa_pdftext bridge in src/main/cpp): the professional
    // PDF engine replacing the hand-written text extractor. Maven
    // Central, so it resolves through the VM mirror too.
    implementation("com.github.mhiew:pdfium-android:1.9.2")
    // Markdown (flexmark-java 0.64.8): full CommonMark + GFM
    // rendering replaces the hand-written subset parser that used to
    // live in TextBookParser (no task lists, footnotes, reference
    // links, autolinks, definition lists or sub/superscript).
    // Maven Central, so it resolves through the VM mirror too.
    // Subscript lives in the gfm-strikethrough artifact
    // (StrikethroughSubscriptExtension covers ~~strike~~ and ~sub~);
    // there is no flexmark-ext-subscript artifact.
    implementation("com.vladsch.flexmark:flexmark:0.64.8")
    implementation("com.vladsch.flexmark:flexmark-ext-tables:0.64.8")
    implementation("com.vladsch.flexmark:flexmark-ext-footnotes:0.64.8")
    implementation("com.vladsch.flexmark:flexmark-ext-gfm-strikethrough:0.64.8")
    implementation("com.vladsch.flexmark:flexmark-ext-gfm-tasklist:0.64.8")
    implementation("com.vladsch.flexmark:flexmark-ext-autolink:0.64.8")
    implementation("com.vladsch.flexmark:flexmark-ext-definition:0.64.8")
    implementation("com.vladsch.flexmark:flexmark-ext-superscript:0.64.8")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    // Robolectric end-to-end tests (standing rule, 2026-11-25):
    // the real app code runs under a simulated Android and is
    // driven like a user, so connected-system bugs (navigation,
    // error surfacing) are caught instead of only isolated
    // subsystem bugs. ui-test-junit4 is the unit-test variant
    // of the Compose test rule; navigation-testing supplies
    // TestNavHostController. Robolectric 4.14.1 is the first
    // version with an android-all for compileSdk 35.
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("androidx.navigation:navigation-testing:2.7.7")
    testImplementation("org.robolectric:robolectric:4.14.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:core:1.6.1")
    // Migration tests (ReaderDbMigrationTest): MigrationTestHelper reads
    // the committed schema JSONs from androidTest assets.
    androidTestImplementation("androidx.room:room-testing:2.6.1")
}
ksp { arg("room.schemaLocation", "$projectDir/schemas") }

// Robolectric fetches its android-all jars at test runtime with its
// own HTTP client (not through Gradle's repositories), so it cannot
// see the VM mirror on its own. Forward the repo URL into the test
// JVM: on this VM ~/.gradle/gradle.properties sets it to the local
// mirror (plain HTTP, no MITM TLS issue); anywhere else it defaults
// to Maven Central, so CI is unaffected.
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    systemProperty(
        "robolectric.dependency.repo.url",
        System.getProperty(
            "robolectric.dependency.repo.url",
            "https://repo.maven.apache.org/maven2"
        )
    )
}

// App UI fonts (Vazirmatn): the TTFs already ship in src/main/assets/fonts,
// so a build-time task copies + renames them into a generated res/font dir.
// R.font.vazirmatn_regular / R.font.vazirmatn_bold then resolve like normal
// resources, with no binary duplication in the repo (the GitHub connector
// can't push binaries, so res/font can't be checked in directly).
android {
    sourceSets {
        getByName("main") {
            res.srcDirs("${layout.buildDirectory.get()}/generated/ui-fonts/res")
        }
    }
}

val copyUiFonts by tasks.registering(Copy::class) {
    from("src/main/assets/fonts") {
        include("Vazirmatn-Regular.ttf")
        rename("Vazirmatn-Regular.ttf", "vazirmatn_regular.ttf")
    }
    from("src/main/assets/fonts") {
        include("Vazirmatn-Bold.ttf")
        rename("Vazirmatn-Bold.ttf", "vazirmatn_bold.ttf")
    }
    into(layout.buildDirectory.dir("generated/ui-fonts/res/font"))
}

tasks.named("preBuild") {
    dependsOn(copyUiFonts)
}
