plugins { id("com.android.library"); id("org.jetbrains.kotlin.android"); id("com.google.devtools.ksp") }
android {
    namespace = "com.novelfa.reader.data"; compileSdk = 35
    defaultConfig { minSdk = 29 }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    
    testOptions { unitTests { isIncludeAndroidResources = true } }
}
dependencies {
    api(project(":core:domain")); api(project(":core:common")); api(project(":core:parser"))
    api("androidx.room:room-runtime:2.6.1"); ksp("androidx.room:room-compiler:2.6.1"); api("androidx.room:room-ktx:2.6.1")
    api("androidx.datastore:datastore-preferences:1.1.1")
    api("io.coil-kt:coil-compose:2.6.0")
    api("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }
