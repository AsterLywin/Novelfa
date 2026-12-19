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
}
