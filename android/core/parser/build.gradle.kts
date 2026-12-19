plugins { id("com.android.library"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.novelfa.reader.parser"; compileSdk = 35
    defaultConfig { minSdk = 29 }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    
    testOptions { unitTests { isIncludeAndroidResources = true } }
}
dependencies {
    api(project(":core:domain")); api(project(":core:common"))
    api("net.lingala.zip4j:zip4j:2.11.5")
    api("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    api("com.github.mhiew:pdfium-android:1.9.2")
    api("com.vladsch.flexmark:flexmark:0.64.8")
    api("com.vladsch.flexmark:flexmark-ext-tables:0.64.8")
    api("com.vladsch.flexmark:flexmark-ext-footnotes:0.64.8")
    api("com.vladsch.flexmark:flexmark-ext-gfm-strikethrough:0.64.8")
    api("com.vladsch.flexmark:flexmark-ext-gfm-tasklist:0.64.8")
    api("com.vladsch.flexmark:flexmark-ext-autolink:0.64.8")
    api("com.vladsch.flexmark:flexmark-ext-definition:0.64.8")
    api("com.vladsch.flexmark:flexmark-ext-superscript:0.64.8")
}
