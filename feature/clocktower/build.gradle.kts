plugins {
    alias(libs.plugins.ai.feature)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ktor.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.feature.clocktower"
}

dependencies {
    implementation(project(":core:ai"))
    implementation(project(":core:avatar"))
    implementation(project(":core:table"))
    implementation(project(":core:tts"))
    implementation(project(":core:repository"))
    implementation(project(":ui:clocktower"))
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.ktor.serialization.json)
    constraints {
        implementation("androidx.lifecycle:lifecycle-viewmodel:2.9.4")
    }
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.coil)
    testImplementation(libs.junit)
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.1")
}
