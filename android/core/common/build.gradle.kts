plugins { id("com.android.library"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.novelfa.reader"; compileSdk = 35
    defaultConfig { minSdk = 29 }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    
    testOptions { unitTests { isIncludeAndroidResources = true } }
}
dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    testImplementation("junit:junit:4.13.2")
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
