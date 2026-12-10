plugins { id("org.jetbrains.kotlin.jvm") }
kotlin { jvmToolchain(21) }
dependencies {
    implementation(libs.jsoup)
    testImplementation(libs.junit)
}
