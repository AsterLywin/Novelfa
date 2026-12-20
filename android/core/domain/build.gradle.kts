plugins { id("org.jetbrains.kotlin.jvm"); id("java-test-fixtures") }
kotlin { jvmToolchain(17) }
dependencies {
    testImplementation("junit:junit:4.13.2")
}
