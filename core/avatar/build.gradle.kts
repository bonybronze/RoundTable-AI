plugins {
    alias(libs.plugins.ai.library)
    alias(libs.plugins.ktor.serialization)
}

android {
    namespace = "com.core.avatar"
    defaultConfig {
        consumerProguardFiles("consumer-rules.pro")
    }
}

dependencies {
    implementation(libs.ktor.serialization.json)
}
