import java.util.Properties

plugins {
    alias(libs.plugins.ai.application)
    alias(libs.plugins.kotlin.compose)
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) {
        file.bufferedReader(Charsets.UTF_8).use(::load)
    }
}
val externalLive2dCoreFile: File? = (
    localProps.getProperty("LIVE2D_CORE_JS")?.takeIf { it.isNotBlank() }
        ?: System.getenv("LIVE2D_CORE_JS")?.takeIf { it.isNotBlank() }
    )?.let { rootProject.file(it) }?.takeIf { it.isFile }
val bundledLive2dCoreFile = file("src/main/assets/live2d/core/live2dcubismcore.min.js")
val generatedLive2dAssetsDir = layout.buildDirectory.dir("generated/live2dCore/assets")

if (!bundledLive2dCoreFile.isFile && externalLive2dCoreFile != null) {
    val syncLive2dCore by tasks.registering(Copy::class) {
        from(externalLive2dCoreFile)
        into(generatedLive2dAssetsDir.map { it.dir("live2d/core") })
        rename { "live2dcubismcore.min.js" }
    }
    android.sourceSets.named("main") {
        assets.srcDir(generatedLive2dAssetsDir)
    }
    tasks.matching { it.name == "preBuild" || (it.name.startsWith("merge") && it.name.endsWith("Assets")) }
        .configureEach { dependsOn(syncLive2dCore) }
}

android {
    namespace = "com.yetote.aifriend"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.yetote.aifriend"
        minSdk = 24
        targetSdk = 36
        versionCode = 124
        versionName = "0.0.124"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        val storePath = localProps.getProperty("RELEASE_STORE_FILE")?.takeIf { it.isNotBlank() }
        val storePass = localProps.getProperty("RELEASE_STORE_PASSWORD")?.takeIf { it.isNotBlank() }
        val alias = localProps.getProperty("RELEASE_KEY_ALIAS")?.takeIf { it.isNotBlank() }
        val keyPass = localProps.getProperty("RELEASE_KEY_PASSWORD")?.takeIf { it.isNotBlank() }
        if (storePath != null && storePass != null && alias != null && keyPass != null) {
            create("release") {
                storeFile = file(storePath)
                storePassword = storePass
                keyAlias = alias
                keyPassword = keyPass
            }
        }
    }

    buildTypes {
        release {
            signingConfigs.findByName("release")?.let { signingConfig = it }
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(project(":feature:home"))
    implementation(project(":core:common"))
    implementation(project(":core:repository"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.material3)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}