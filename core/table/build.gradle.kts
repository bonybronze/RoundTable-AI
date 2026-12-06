plugins {
    alias(libs.plugins.ai.library)
    alias(libs.plugins.ktor.serialization)
}

android {
    namespace = "com.core.table"
}

dependencies {
    implementation(project(":core:ai"))
    implementation(project(":core:common"))
    implementation(libs.ktor.serialization.json)
    testImplementation(libs.junit)
}
