import com.android.build.api.variant.LibraryAndroidComponentsExtension
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.util.Properties
import javax.inject.Inject

plugins {
    alias(libs.plugins.ai.library)
    alias(libs.plugins.ktor.serialization)
}

abstract class SyncLive2dCoreTask : DefaultTask() {
    @get:Inject
    abstract val fs: FileSystemOperations

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val coreFile: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun sync() {
        val targetDir = outputDir.get().asFile
        fs.sync {
            from(coreFile.get().asFile)
            into(File(targetDir, "live2d/core"))
            rename { "live2dcubismcore.min.js" }
        }
    }
}

abstract class SyncArtLive2dModelsTask : DefaultTask() {
    @get:Inject
    abstract val fs: FileSystemOperations

    @get:InputDirectory
    @get:Optional
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val artDir: DirectoryProperty

    @get:Input
    abstract val reservedDirs: SetProperty<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun sync() {
        val out = outputDir.get().asFile
        val sourceRoot = artDir.orNull?.asFile
        if (sourceRoot == null || !sourceRoot.isDirectory) {
            fs.delete { delete(out) }
            out.mkdirs()
            return
        }

        val reserved = reservedDirs.get()
        val allowedRuntimeSuffixes = listOf(
            ".model3.json",
            ".moc3",
            ".physics3.json",
            ".cdi3.json",
            ".pose3.json",
            ".userdata3.json",
            ".exp3.json",
            ".motion3.json",
            ".png",
            ".webp",
            ".jpg",
            ".jpeg"
        )
        val allowedExactNames = setOf("skin.json", "source.txt")
        val validCache = HashMap<String, Boolean>()

        fun isAllowedRuntimeFile(fileName: String): Boolean {
            val lower = fileName.lowercase()
            return lower in allowedExactNames || allowedRuntimeSuffixes.any { lower.endsWith(it) }
        }

        fun hasValidCubismModel(dir: File): Boolean = validCache.getOrPut(dir.name) {
            if (!dir.isDirectory) return@getOrPut false
            var hasModel3 = false
            var hasMoc3 = false
            dir.walkTopDown().maxDepth(3).forEach { f ->
                if (f.isFile) {
                    val lower = f.name.lowercase()
                    if (lower.endsWith(".model3.json")) hasModel3 = true
                    if (lower.endsWith(".moc3")) hasMoc3 = true
                }
            }
            hasModel3 && hasMoc3
        }

        fs.sync {
            into(File(out, "live2d"))
            includeEmptyDirs = false
            from(sourceRoot) {
                include { element ->
                    val segs = element.relativePath.segments
                    if (segs.isEmpty()) return@include false
                    val topName = segs[0]
                    if (topName.startsWith(".") || topName in reserved) return@include false
                    val topDir = File(sourceRoot, topName)
                    if (!hasValidCubismModel(topDir)) return@include false
                    if (element.isDirectory) true else segs.size >= 2 && isAllowedRuntimeFile(element.name)
                }
            }
        }
    }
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
val artLive2dDir = rootProject.file("art/live2d")

android {
    namespace = "com.core.live2d"
}

val androidComponents = extensions.getByType(LibraryAndroidComponentsExtension::class.java)

if (!bundledLive2dCoreFile.isFile && externalLive2dCoreFile != null) {
    val syncLive2dCore = tasks.register("syncLive2dCore", SyncLive2dCoreTask::class.java) {
        coreFile.set(externalLive2dCoreFile)
    }
    androidComponents.onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(
            syncLive2dCore,
            SyncLive2dCoreTask::outputDir
        )
    }
}

val builtInAssetDirs = file("src/main/assets/live2d")
    .listFiles()
    ?.filter { it.isDirectory }
    ?.map { it.name }
    ?.toSet()
    .orEmpty()

val syncArtLive2dModels = tasks.register("syncArtLive2dModels", SyncArtLive2dModelsTask::class.java) {
    if (artLive2dDir.isDirectory) {
        artDir.set(artLive2dDir)
    }
    reservedDirs.set(builtInAssetDirs + setOf("core", "lib"))
}

androidComponents.onVariants { variant ->
    variant.sources.assets?.addGeneratedSourceDirectory(
        syncArtLive2dModels,
        SyncArtLive2dModelsTask::outputDir
    )
}

dependencies {
    implementation(project(":core:avatar"))
    implementation(libs.ktor.serialization.json)
}
