import java.util.Properties

plugins {
    alias(libs.plugins.ai.library)
    alias(libs.plugins.ktor.serialization)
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

android {
    namespace = "com.core.live2d"
}

if (!bundledLive2dCoreFile.isFile && externalLive2dCoreFile != null) {
    val syncLive2dCore by tasks.registering(Copy::class) {
        from(externalLive2dCoreFile)
        into(generatedLive2dAssetsDir.map { it.dir("live2d/core") })
        rename { "live2dcubismcore.min.js" }
    }
    android.sourceSets.named("main") {
        assets.directories.add(generatedLive2dAssetsDir.get().asFile.absolutePath)
    }
    tasks.matching { it.name == "preBuild" || (it.name.startsWith("merge") && it.name.endsWith("Assets")) }
        .configureEach { dependsOn(syncLive2dCore) }
}

dependencies {
    implementation(project(":core:avatar"))
    implementation(libs.ktor.serialization.json)
}
