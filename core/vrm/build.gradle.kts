plugins {
    alias(libs.plugins.ai.library)
    alias(libs.plugins.ktor.serialization)
}

android {
    namespace = "com.core.vrm"
}

dependencies {
    implementation(project(":core:avatar"))
    implementation(libs.ktor.serialization.json)
}
