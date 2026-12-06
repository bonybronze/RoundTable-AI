import com.android.build.api.variant.LibraryAndroidComponentsExtension
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.awt.AlphaComposite
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.util.Properties
import javax.imageio.ImageIO
import javax.inject.Inject
import kotlin.math.roundToInt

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

    @get:Input
    abstract val maxTextureDimension: Property<Int>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun sync() {
        val out = outputDir.get().asFile
        val live2dOut = File(out, "live2d")
        val sourceRoot = artDir.orNull?.asFile
        val maxDim = maxTextureDimension.get().coerceAtLeast(256)

        if (sourceRoot == null || !sourceRoot.isDirectory) {
            fs.delete { delete(out) }
            out.mkdirs()
            return
        }

        val stampFile = File(out, ".max_dim")
        if (!stampFile.isFile || stampFile.readText().trim() != maxDim.toString()) {
            fs.delete { delete(live2dOut) }
        }
        out.mkdirs()
        live2dOut.mkdirs()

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
            dir.walkTopDown().maxDepth(6).forEach { f ->
                if (f.isFile) {
                    val lower = f.name.lowercase()
                    if (lower.endsWith(".model3.json")) hasModel3 = true
                    if (lower.endsWith(".moc3")) hasMoc3 = true
                }
            }
            hasModel3 && hasMoc3
        }

        fun readImageSize(file: File): Pair<Int, Int>? {
            return runCatching {
                ImageIO.createImageInputStream(file)?.use { iis ->
                    val readers = ImageIO.getImageReaders(iis)
                    if (!readers.hasNext()) return@use null
                    val reader = readers.next()
                    try {
                        reader.setInput(iis, true, true)
                        reader.getWidth(0) to reader.getHeight(0)
                    } finally {
                        reader.dispose()
                    }
                }
            }.getOrNull()
        }

        fun downscaleImage(srcFile: File, dstFile: File, srcW: Int, srcH: Int, maxSide: Int): Boolean {
            val scale = maxSide.toDouble() / maxOf(srcW, srcH).toDouble()
            val targetW = (srcW * scale).roundToInt().coerceAtLeast(1)
            val targetH = (srcH * scale).roundToInt().coerceAtLeast(1)
            val src = ImageIO.read(srcFile) ?: return false
            val hasAlpha = src.colorModel.hasAlpha()
            val workType = if (hasAlpha) BufferedImage.TYPE_INT_ARGB_PRE else BufferedImage.TYPE_INT_RGB

            var current = BufferedImage(srcW, srcH, workType).also { buf ->
                val g = buf.createGraphics()
                g.composite = AlphaComposite.Src
                g.drawImage(src, 0, 0, null)
                g.dispose()
                src.flush()
            }

            var curW = srcW
            var curH = srcH
            while (curW > targetW * 2 || curH > targetH * 2) {
                val nextW = (curW / 2).coerceAtLeast(targetW)
                val nextH = (curH / 2).coerceAtLeast(targetH)
                val next = BufferedImage(nextW, nextH, workType)
                val g = next.createGraphics()
                g.composite = AlphaComposite.Src
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
                g.drawImage(current, 0, 0, nextW, nextH, null)
                g.dispose()
                current.flush()
                current = next
                curW = nextW
                curH = nextH
            }

            val finalType = if (hasAlpha) BufferedImage.TYPE_INT_ARGB else BufferedImage.TYPE_INT_RGB
            val output = BufferedImage(targetW, targetH, finalType)
            val g = output.createGraphics()
            g.composite = AlphaComposite.Src
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            g.drawImage(current, 0, 0, targetW, targetH, null)
            g.dispose()
            current.flush()

            val ext = srcFile.extension.lowercase()
            val format = if (!hasAlpha && (ext == "jpg" || ext == "jpeg")) "jpg" else "png"
            val written = ImageIO.write(output, format, dstFile)
            output.flush()
            return written
        }

        val desired = LinkedHashMap<String, File>()
        sourceRoot.listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") && it.name !in reserved && hasValidCubismModel(it) }
            ?.sortedBy { it.name }
            ?.forEach { topDir ->
                topDir.walkTopDown().forEach { f ->
                    if (f.isFile && isAllowedRuntimeFile(f.name)) {
                        val rel = f.relativeTo(sourceRoot).invariantSeparatorsPath
                        desired[rel] = f
                    }
                }
            }

        live2dOut.walkBottomUp().forEach { existing ->
            if (existing == live2dOut) return@forEach
            val rel = existing.relativeTo(live2dOut).invariantSeparatorsPath
            if (existing.isFile) {
                if (rel !in desired) existing.delete()
            } else if (existing.isDirectory) {
                if (existing.listFiles().isNullOrEmpty()) existing.delete()
            }
        }

        var downscaledCount = 0
        for ((rel, srcFile) in desired) {
            val dstFile = File(live2dOut, rel)
            if (dstFile.isFile && dstFile.lastModified() == srcFile.lastModified()) {
                continue
            }
            dstFile.parentFile?.mkdirs()
            val ext = srcFile.extension.lowercase()
            val dims = if (ext == "png" || ext == "jpg" || ext == "jpeg") readImageSize(srcFile) else null
            val resized = if (dims != null && maxOf(dims.first, dims.second) > maxDim) {
                runCatching {
                    downscaleImage(srcFile, dstFile, dims.first, dims.second, maxDim)
                }.getOrDefault(false)
            } else {
                false
            }
            if (resized) {
                downscaledCount++
            } else {
                srcFile.copyTo(dstFile, overwrite = true)
            }
            dstFile.setLastModified(srcFile.lastModified())
        }
        stampFile.writeText(maxDim.toString())
        if (downscaledCount > 0) {
            logger.lifecycle("Live2D syncArtLive2dModels: downscaled $downscaledCount high-res texture(s) to <= ${maxDim}px")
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
    maxTextureDimension.set(2048)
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
