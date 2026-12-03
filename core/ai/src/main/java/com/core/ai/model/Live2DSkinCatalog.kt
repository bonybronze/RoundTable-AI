package com.core.ai.model

import android.content.Context
import android.content.res.AssetManager
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipInputStream

/** 虚拟形象渲染引擎类型。 */
enum class AvatarEngine {
    LIVE2D,
    VRM;

    companion object {
        fun fromPath(path: String?): AvatarEngine =
            if (path != null && path.trim().endsWith(".vrm", ignoreCase = true)) VRM else LIVE2D
    }
}

/**
 * 虚拟形象皮套描述（统一承载内置 Live2D 与 VRM / 用户本地导入的 `.vrm` 模型）。
 *
 * - 内置 Live2D 位于 `assets/live2d/`；
 * - 内置 VRM 位于 `assets/vrm/`；
 * - 用户导入的本地 `.vrm` 保存于 `filesDir/vrm_models/`，[modelPath] 形如 `local/<id>/avatar.vrm`。
 */
data class Live2DSkin(
    val id: String,
    val name: String,
    val modelPath: String,
    val category: String = DEFAULT_CATEGORY,
    val subtitle: String = "",
    val tags: List<String> = emptyList(),
    /** 相对于对应引擎根目录的缩略图路径（可选），为空时由 UI 自动抓拍半身像或渲染徽章。 */
    val previewPath: String? = null,
    val isDefault: Boolean = false,
    val engine: AvatarEngine = AvatarEngine.fromPath(modelPath),
    val isLocal: Boolean = false
) {
    companion object {
        const val DEFAULT_CATEGORY = "默认"
    }
}

@Serializable
internal data class Live2DSkinManifestEntry(
    val id: String = "",
    val name: String = "",
    val modelPath: String = "",
    val category: String = Live2DSkin.DEFAULT_CATEGORY,
    val subtitle: String = "",
    val tags: List<String> = emptyList(),
    val previewPath: String? = null,
    @SerialName("default")
    val isDefault: Boolean = false
)

object Live2DSkinCatalog {

    private const val ASSETS_ROOT = "live2d"
    private const val VRM_ASSETS_ROOT = "vrm"
    private const val CORE_JS_PATH = "$ASSETS_ROOT/core/live2dcubismcore.min.js"
    private const val MANIFEST_PATH = "$ASSETS_ROOT/skins.json"
    private const val VRM_MANIFEST_PATH = "$VRM_ASSETS_ROOT/skins.json"
    private const val FOLDER_META_FILE = "skin.json"
    private const val LOCAL_VRM_DIR = "vrm_models"
    private const val LOCAL_PATH_PREFIX = "local/"
    private const val LOCAL_VRM_FILENAME = "avatar.vrm"
    private const val MAX_LOCAL_VRM_MB = 500
    private const val MAX_LOCAL_VRM_BYTES = MAX_LOCAL_VRM_MB.toLong() * 1024L * 1024L
    private const val MAX_VRM_PER_ZIP = 6
    private val SKIP_DIRS = setOf("core", "lib")
    private val PREVIEW_CANDIDATES = listOf("preview.png", "preview.webp", "preview.jpg", "icon.png")
    private val localImportSeq = AtomicInteger(0)

    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var cached: List<Live2DSkin>? = null

    private val _version = MutableStateFlow(0)
    /** 目录变化版本号（导入或删除本地 `.vrm` 时递增，供界面即时刷新）。 */
    val version: StateFlow<Int> = _version.asStateFlow()

    /**
     * 检查 Live2D 专有运行时 `live2dcubismcore.min.js` 是否已打包进 APK assets。
     * GitHub 源码仓库默认不包含该文件；缺失时跳过 Live2D 皮套，不影响 MIT 开源渲染的 VRM 模型。
     */
    fun isCoreAvailable(context: Context): Boolean =
        assetExists(context.applicationContext.assets, CORE_JS_PATH)

    /**
     * 读取当前可用形象目录（内置 Live2D + 内置 VRM + 本地导入 `.vrm`，线程安全缓存）。
     */
    fun all(context: Context): List<Live2DSkin> {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val appCtx = context.applicationContext
            val assets = appCtx.assets
            val live2dSkins = loadFromAssets(assets)
            val assetVrmSkins = loadVrmFromAssets(assets)
            val localVrmSkins = loadLocalVrms(localVrmRoot(appCtx))
            val loaded = mergeSkins(live2dSkins + assetVrmSkins, localVrmSkins)
            cached = loaded
            return loaded
        }
    }

    /** 清空缓存（测试、导入或删除模型时调用）。 */
    fun clearCache() {
        cached = null
        _version.value = _version.value + 1
    }

    /**
     * 从系统文件选择器返回的 [Uri] 导入本地 `.vrm` 模型到应用私有目录。
     * 不需要重新编译 APK，也不向 WebView 暴露 `file://` 或外部存储权限。
     */
    suspend fun importLocalVrm(context: Context, uri: Uri): Result<Live2DSkin> =
        withContext(Dispatchers.IO) {
            runCatching {
                val appCtx = context.applicationContext
                val root = localVrmRoot(appCtx)
                if (!root.exists()) root.mkdirs()

                val rawFileName = resolveDisplayName(appCtx, uri) ?: "custom.vrm"
                val tmpFile = File(root, "import_${System.currentTimeMillis()}.tmp")
                try {
                    val copiedBytes = appCtx.contentResolver.openInputStream(uri)?.use { input ->
                        copyStreamToFile(input, tmpFile)
                    } ?: throw IllegalStateException("无法读取所选文件，请重新选择")

                    if (copiedBytes <= 0L) {
                        throw IllegalArgumentException("所选文件为空")
                    }

                    finalizeImportedPayload(
                        appCtx = appCtx,
                        root = root,
                        tmpFile = tmpFile,
                        rawFileName = rawFileName,
                        fallbackSourceLabel = "本地导入",
                        nameOverride = null
                    ).first()
                } finally {
                    if (tmpFile.exists()) tmpFile.delete()
                }
            }
        }

    /**
     * 通过 HTTPS 社区直链下载并校验导入 `.vrm` 模型到应用私有目录。
     */
    suspend fun importRemoteVrm(
        context: Context,
        rawUrl: String,
        displayNameOverride: String? = null,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<Live2DSkin> =
        withContext(Dispatchers.IO) {
            runCatching {
                val validUrl = validateRemoteVrmUrl(rawUrl)
                val appCtx = context.applicationContext
                val root = localVrmRoot(appCtx)
                if (!root.exists()) root.mkdirs()

                val fileFromUrl = runCatching {
                    URI(validUrl).path?.substringAfterLast('/')?.trim()?.takeIf { it.isNotEmpty() }
                }.getOrNull() ?: "community.vrm"
                val tmpFile = File(root, "download_${System.currentTimeMillis()}.tmp")
                var conn: HttpURLConnection? = null
                try {
                    var currentUrl = validUrl
                    var hops = 0
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val nextConn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                            instanceFollowRedirects = false
                            connectTimeout = 15_000
                            readTimeout = 30_000
                            setRequestProperty("User-Agent", "RoundTable-AI/Android")
                        }
                        conn = nextConn
                        val code = nextConn.responseCode
                        if (code in 300..399) {
                            val loc = nextConn.getHeaderField("Location")?.trim().orEmpty()
                            nextConn.disconnect()
                            if (loc.isEmpty() || ++hops > 4) {
                                throw IllegalStateException("下载重定向次数过多或地址无效")
                            }
                            val resolved = URL(URL(currentUrl), loc).toString()
                            currentUrl = validateRemoteVrmUrl(resolved)
                            continue
                        }
                        if (code !in 200..299) {
                            throw IllegalStateException("下载失败（HTTP $code），请检查链接或网络环境")
                        }
                        val totalBytes = nextConn.contentLengthLong.coerceAtLeast(-1L)
                        if (totalBytes > MAX_LOCAL_VRM_BYTES) {
                            throw IllegalArgumentException("模型文件超过 $MAX_LOCAL_VRM_MB MB 上限")
                        }
                        val copied = nextConn.inputStream.use { input ->
                            copyStreamToFile(input, tmpFile, totalBytes, onProgress)
                        }
                        if (copied <= 0L) {
                            throw IllegalArgumentException("下载内容为空")
                        }
                        break
                    }

                    finalizeImportedPayload(
                        appCtx = appCtx,
                        root = root,
                        tmpFile = tmpFile,
                        rawFileName = fileFromUrl,
                        fallbackSourceLabel = "社区下载",
                        nameOverride = displayNameOverride
                    ).first()
                } finally {
                    conn?.disconnect()
                    if (tmpFile.exists()) tmpFile.delete()
                }
            }
        }

    internal fun validateRemoteVrmUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        require(trimmed.isNotEmpty()) { "请输入模型下载链接" }
        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: throw IllegalArgumentException("链接格式无效")
        require(uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()) {
            "仅支持安全的 https:// 模型下载链接"
        }
        return uri.toString()
    }

    private suspend fun copyStreamToFile(
        input: InputStream,
        tmpFile: File,
        totalBytes: Long = -1L,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Long = FileOutputStream(tmpFile).use { output ->
        val buf = ByteArray(32 * 1024)
        var total = 0L
        var lastReported = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > MAX_LOCAL_VRM_BYTES) {
                throw IllegalArgumentException("模型文件超过 $MAX_LOCAL_VRM_MB MB 上限")
            }
            output.write(buf, 0, n)
            if (total - lastReported >= 65_536L || (totalBytes > 0L && total >= totalBytes)) {
                lastReported = total
                onProgress(total, totalBytes)
            }
        }
        onProgress(total, totalBytes)
        total
    }

    internal fun finalizeImportedPayload(
        appCtx: Context,
        root: File,
        tmpFile: File,
        rawFileName: String,
        fallbackSourceLabel: String,
        nameOverride: String?
    ): List<Live2DSkin> {
        val skins = if (isZipFile(tmpFile) || rawFileName.endsWith(".zip", ignoreCase = true)) {
            extractVrmsFromZip(
                zipFile = tmpFile,
                root = root,
                fallbackSourceLabel = fallbackSourceLabel,
                nameOverride = nameOverride
            )
        } else {
            listOf(
                saveValidatedVrmFile(
                    root = root,
                    vrmTempFile = tmpFile,
                    rawFileName = rawFileName,
                    fallbackSourceLabel = fallbackSourceLabel,
                    nameOverride = nameOverride
                )
            )
        }
        clearCache()
        all(appCtx)
        return skins
    }

    internal fun extractVrmsFromZip(
        zipFile: File,
        root: File,
        fallbackSourceLabel: String,
        nameOverride: String? = null
    ): List<Live2DSkin> {
        if (!root.exists()) root.mkdirs()
        val imported = ArrayList<Live2DSkin>()
        val extractedTitles = HashSet<String>()
        var totalExtractedBytes = 0L

        ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val rawEntryName = entry.name.replace('\\', '/')
                val isSafeVrm = !entry.isDirectory &&
                    !rawEntryName.contains("..") &&
                    !rawEntryName.startsWith("__MACOSX/") &&
                    !rawEntryName.contains("/__MACOSX/") &&
                    rawEntryName.lowercase().endsWith(".vrm")

                if (isSafeVrm && imported.size < MAX_VRM_PER_ZIP) {
                    val entryFileName = rawEntryName.substringAfterLast('/').ifBlank { "model.vrm" }
                    val extractedTmp = File(root, "zip_entry_${System.currentTimeMillis()}_${localImportSeq.incrementAndGet()}.tmp")
                    try {
                        val buf = ByteArray(32 * 1024)
                        var entryBytes = 0L
                        FileOutputStream(extractedTmp).use { out ->
                            while (true) {
                                val n = zis.read(buf)
                                if (n < 0) break
                                entryBytes += n
                                totalExtractedBytes += n
                                if (totalExtractedBytes > MAX_LOCAL_VRM_BYTES) {
                                    throw IllegalArgumentException("压缩包解压体积超过 $MAX_LOCAL_VRM_MB MB 上限")
                                }
                                out.write(buf, 0, n)
                            }
                        }
                        if (entryBytes >= 20L) {
                            val parsed = runCatching { VrmMetadataParser.parse(extractedTmp) }.getOrNull()
                            if (parsed != null) {
                                val entryStem = entryFileName.substringBeforeLast('.').trim()
                                val baseTitle = nameOverride?.trim()?.takeIf { it.isNotEmpty() }
                                    ?: parsed.title
                                    ?: entryStem
                                val finalTitle = if (extractedTitles.add(baseTitle)) {
                                    baseTitle
                                } else {
                                    "$baseTitle ($entryStem)"
                                }
                                imported += saveValidatedVrmFile(
                                    root = root,
                                    vrmTempFile = extractedTmp,
                                    rawFileName = entryFileName,
                                    fallbackSourceLabel = fallbackSourceLabel,
                                    nameOverride = finalTitle,
                                    preParsedMeta = parsed
                                )
                            }
                        }
                    } finally {
                        if (extractedTmp.exists()) extractedTmp.delete()
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        if (imported.isEmpty()) {
            throw IllegalArgumentException(
                "压缩包内未找到 .vrm 模型（部分 BOOTH 作品仅包含 .vroid / UnityPackage 工程或贴图，请在商品说明确认是否含 VRM 文件）"
            )
        }
        return imported
    }

    private fun isZipFile(file: File): Boolean {
        if (!file.isFile || file.length() < 4L) return false
        val header = ByteArray(4)
        file.inputStream().use { input ->
            if (input.read(header) < 4) return false
        }
        return header[0] == 0x50.toByte() && header[1] == 0x4B.toByte() &&
            ((header[2] == 0x03.toByte() && header[3] == 0x04.toByte()) ||
                (header[2] == 0x05.toByte() && header[3] == 0x06.toByte()))
    }

    private fun saveValidatedVrmFile(
        root: File,
        vrmTempFile: File,
        rawFileName: String,
        fallbackSourceLabel: String,
        nameOverride: String?,
        preParsedMeta: VrmMetadata? = null
    ): Live2DSkin {
        val meta = preParsedMeta ?: VrmMetadataParser.parse(vrmTempFile)
        val baseStem = rawFileName.substringBeforeLast('.')
            .replace(Regex("[^a-zA-Z0-9_-]"), "_")
            .trim('_')
            .take(20)
            .ifEmpty { "model" }
        var uniqueId: String
        do {
            val suffix = localImportSeq.incrementAndGet()
            uniqueId = "vrm_${baseStem}_${java.lang.Long.toHexString(System.currentTimeMillis()).takeLast(5)}_$suffix"
        } while (File(root, uniqueId).exists())

        val modelDir = File(root, uniqueId)
        if (!modelDir.exists()) modelDir.mkdirs()

        val targetFile = File(modelDir, LOCAL_VRM_FILENAME)
        if (!vrmTempFile.renameTo(targetFile)) {
            vrmTempFile.copyTo(targetFile, overwrite = true)
            vrmTempFile.delete()
        }

        val displayName = nameOverride?.trim()?.takeIf { it.isNotEmpty() }
            ?: meta.title
            ?: rawFileName.substringBeforeLast('.').trim().ifEmpty { uniqueId }
        val subtitle = buildString {
            append("VRM ")
            append(meta.specVersion)
            if (!meta.author.isNullOrBlank()) {
                append(" · ")
                append(meta.author)
            } else {
                append(" · ")
                append(fallbackSourceLabel)
            }
        }
        val entry = Live2DSkinManifestEntry(
            id = uniqueId,
            name = displayName,
            modelPath = "$LOCAL_PATH_PREFIX$uniqueId/$LOCAL_VRM_FILENAME",
            category = "本地 VRM",
            subtitle = subtitle,
            tags = listOf("VRM", meta.specVersion),
        )
        File(modelDir, FOLDER_META_FILE).writeText(
            json.encodeToString(entry),
            Charsets.UTF_8
        )
        return Live2DSkin(
            id = entry.id,
            name = entry.name,
            modelPath = entry.modelPath,
            category = entry.category,
            subtitle = entry.subtitle,
            tags = entry.tags,
            engine = AvatarEngine.VRM,
            isLocal = true
        )
    }

    /** 删除由用户导入的本地 VRM 模型（内置资源不受影响）。 */
    suspend fun deleteLocalSkin(context: Context, skinId: String): Boolean =
        withContext(Dispatchers.IO) {
            if (!isSafeSingleSegment(skinId)) return@withContext false
            val appCtx = context.applicationContext
            val root = localVrmRoot(appCtx).canonicalFile
            val targetDir = File(root, skinId).canonicalFile
            if (!targetDir.path.startsWith(root.path + File.separator) || !targetDir.isDirectory) {
                return@withContext false
            }
            val deleted = targetDir.deleteRecursively()
            if (deleted) clearCache()
            deleted
        }

    /** 解析本地导入 VRM 的受限私有文件路径；仅允许 `filesDir/vrm_models/` 下的 `.vrm` 文件。 */
    fun localVrmFile(context: Context, relativePath: String): File? {
        val cleaned = relativePath.trimStart('/')
        if (!cleaned.startsWith(LOCAL_PATH_PREFIX) || cleaned.contains("..")) return null
        val sub = cleaned.removePrefix(LOCAL_PATH_PREFIX)
        if (sub.isEmpty() || !sub.endsWith(".vrm", ignoreCase = true)) return null
        val root = localVrmRoot(context.applicationContext).canonicalFile
        val target = File(root, sub).canonicalFile
        if (!target.path.startsWith(root.path + File.separator)) return null
        return target.takeIf { it.isFile }
    }

    internal fun localVrmRoot(context: Context): File =
        File(context.applicationContext.filesDir, LOCAL_VRM_DIR)

    internal fun loadLocalVrms(root: File): List<Live2DSkin> {
        if (!root.isDirectory) return emptyList()
        val dirs = root.listFiles()
            ?.filter { it.isDirectory && isSafeSingleSegment(it.name) }
            ?.sortedByDescending { it.lastModified() }
            ?: return emptyList()
        val out = ArrayList<Live2DSkin>(dirs.size)
        for (dir in dirs) {
            val vrmFile = File(dir, LOCAL_VRM_FILENAME).takeIf { it.isFile }
                ?: dir.listFiles()?.firstOrNull { it.isFile && it.name.endsWith(".vrm", ignoreCase = true) }
                ?: continue
            val modelPath = "$LOCAL_PATH_PREFIX${dir.name}/${vrmFile.name}"
            val metaFile = File(dir, FOLDER_META_FILE)
            val meta = if (metaFile.isFile) {
                runCatching { parseSingleSkinJson(metaFile.readText(Charsets.UTF_8)) }.getOrNull()
            } else {
                null
            }
            out += Live2DSkin(
                id = meta?.id?.takeIf { it.isNotBlank() } ?: dir.name,
                name = meta?.name?.takeIf { it.isNotBlank() } ?: dir.name,
                modelPath = modelPath,
                category = meta?.category?.takeIf { it.isNotBlank() } ?: "本地 VRM",
                subtitle = meta?.subtitle.orEmpty().ifBlank { "本地导入 VRM 模型" },
                tags = meta?.tags?.ifEmpty { listOf("VRM") } ?: listOf("VRM"),
                isDefault = false,
                engine = AvatarEngine.VRM,
                isLocal = true
            )
        }
        return out
    }

    internal fun loadFromAssets(assets: AssetManager): List<Live2DSkin> {
        if (!assetExists(assets, CORE_JS_PATH)) return emptyList()
        val manifest = runCatching {
            assets.open(MANIFEST_PATH).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrNull()?.let(::parseCatalogJson).orEmpty()

        val validManifest = manifest.filter { entry ->
            entry.modelPath.isNotBlank() && assetExists(assets, "$ASSETS_ROOT/${entry.modelPath}")
        }

        val discovered = discoverSkinFolders(assets, ASSETS_ROOT, ".model3.json")
        return mergeSkins(validManifest, discovered)
    }

    internal fun loadVrmFromAssets(assets: AssetManager): List<Live2DSkin> {
        val manifest = runCatching {
            assets.open(VRM_MANIFEST_PATH).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrNull()?.let(::parseCatalogJson).orEmpty()

        val validManifest = manifest.filter { entry ->
            entry.modelPath.isNotBlank() && assetExists(assets, "$VRM_ASSETS_ROOT/${entry.modelPath}")
        }

        val discovered = discoverSkinFolders(assets, VRM_ASSETS_ROOT, ".vrm")
        return mergeSkins(validManifest, discovered)
    }

    private fun discoverSkinFolders(
        assets: AssetManager,
        assetsRoot: String,
        modelSuffix: String
    ): List<Live2DSkin> {
        val result = ArrayList<Live2DSkin>()
        val topEntries = runCatching { assets.list(assetsRoot) }.getOrNull().orEmpty().sorted()
        for (entry in topEntries) {
            if (entry in SKIP_DIRS || entry.contains('.')) continue
            scanDir(assets, assetsRoot, relativeDir = entry, depth = 1, modelSuffix = modelSuffix, out = result)
        }
        return result
    }

    private fun scanDir(
        assets: AssetManager,
        assetsRoot: String,
        relativeDir: String,
        depth: Int,
        modelSuffix: String,
        out: MutableList<Live2DSkin>
    ) {
        if (depth > 3) return
        val fullDir = "$assetsRoot/$relativeDir"
        val items = runCatching { assets.list(fullDir) }.getOrNull().orEmpty().sorted()
        if (items.isEmpty()) return

        val modelFile = items.firstOrNull { it.endsWith(modelSuffix, ignoreCase = true) }
        if (modelFile != null) {
            val modelPath = "$relativeDir/$modelFile"
            val previewFile = PREVIEW_CANDIDATES.firstOrNull { candidate ->
                items.any { it.equals(candidate, ignoreCase = true) }
            }
            val meta = if (items.contains(FOLDER_META_FILE)) {
                runCatching {
                    assets.open("$fullDir/$FOLDER_META_FILE")
                        .bufferedReader(Charsets.UTF_8)
                        .use { parseSingleSkinJson(it.readText()) }
                }.getOrNull()
            } else {
                null
            }
            val derivedId = deriveId(relativeDir, modelFile)
            out += Live2DSkin(
                id = meta?.id?.takeIf { it.isNotBlank() } ?: derivedId,
                name = meta?.name?.takeIf { it.isNotBlank() } ?: formatDisplayName(derivedId),
                modelPath = modelPath,
                category = meta?.category?.takeIf { it.isNotBlank() } ?: Live2DSkin.DEFAULT_CATEGORY,
                subtitle = meta?.subtitle.orEmpty(),
                tags = meta?.tags.orEmpty(),
                previewPath = meta?.previewPath?.takeIf {
                    it.isNotBlank() && assetExists(assets, "$assetsRoot/$it")
                } ?: previewFile?.let { "$relativeDir/$it" },
                isDefault = meta?.isDefault == true,
                engine = AvatarEngine.fromPath(modelPath),
                isLocal = false
            )
            return
        }

        for (child in items) {
            if (child.contains('.')) continue
            scanDir(assets, assetsRoot, relativeDir = "$relativeDir/$child", depth = depth + 1, modelSuffix = modelSuffix, out = out)
        }
    }

    private fun assetExists(assets: AssetManager, path: String): Boolean =
        runCatching { assets.open(path).use { true } }.getOrDefault(false)

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = c.getString(idx)?.trim()
                        if (!name.isNullOrEmpty()) return name
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun isSafeSingleSegment(segment: String): Boolean =
        segment.isNotEmpty() && !segment.contains('/') && !segment.contains('\\') && !segment.contains("..")

    internal fun parseCatalogJson(raw: String): List<Live2DSkin> {
        val entries = runCatching {
            json.decodeFromString<List<Live2DSkinManifestEntry>>(raw)
        }.getOrElse { return emptyList() }
        return entries.mapNotNull { entry ->
            val modelPath = entry.modelPath.trim().trimStart('/')
            if (modelPath.isEmpty() || modelPath.contains("..")) return@mapNotNull null
            val id = entry.id.trim().ifEmpty { deriveId(modelPath.substringBeforeLast('/', ""), modelPath.substringAfterLast('/')) }
            Live2DSkin(
                id = id,
                name = entry.name.trim().ifEmpty { formatDisplayName(id) },
                modelPath = modelPath,
                category = entry.category.trim().ifEmpty { Live2DSkin.DEFAULT_CATEGORY },
                subtitle = entry.subtitle.trim(),
                tags = entry.tags.map { it.trim() }.filter { it.isNotEmpty() },
                previewPath = entry.previewPath?.trim()?.trimStart('/')?.takeIf { it.isNotEmpty() },
                isDefault = entry.isDefault,
                engine = AvatarEngine.fromPath(modelPath),
                isLocal = false
            )
        }
    }

    private fun parseSingleSkinJson(raw: String): Live2DSkinManifestEntry? =
        runCatching { json.decodeFromString<Live2DSkinManifestEntry>(raw) }.getOrNull()

    /**
     * 合并清单元数据与目录自动扫描结果：
     * 清单条目排在前面并决定展示名称、分类、标签；仅靠目录扫描/本地导入的模型补在后面，
     * 同时把扫描到的 `preview.png` 回填给没有手写 `previewPath` 的清单条目。
     */
    internal fun mergeSkins(
        manifest: List<Live2DSkin>,
        discovered: List<Live2DSkin>
    ): List<Live2DSkin> {
        val discoveredByPath = discovered.associateBy { it.modelPath }
        val merged = ArrayList<Live2DSkin>(manifest.size + discovered.size)
        val seenIds = HashSet<String>()
        val seenPaths = HashSet<String>()

        for (item in manifest) {
            if (!seenIds.add(item.id) || !seenPaths.add(item.modelPath)) continue
            val scanned = discoveredByPath[item.modelPath]
            val enriched = if (item.previewPath == null && scanned?.previewPath != null) {
                item.copy(previewPath = scanned.previewPath)
            } else {
                item
            }
            merged += enriched
        }

        for (item in discovered) {
            if (item.modelPath in seenPaths) continue
            var uniqueId = item.id
            if (uniqueId in seenIds) {
                uniqueId = item.modelPath
                    .replace('/', '_')
                    .removeSuffix(".model3.json")
                    .removeSuffix(".vrm")
            }
            if (seenIds.add(uniqueId) && seenPaths.add(item.modelPath)) {
                merged += if (uniqueId == item.id) item else item.copy(id = uniqueId)
            }
        }
        return merged
    }

    /** 按关键字（名称 / 分类 / 副标题 / 标签 / id）和可选分类过滤，支撑 20+ 皮套快速查找。 */
    fun search(
        skins: List<Live2DSkin>,
        query: String,
        category: String? = null
    ): List<Live2DSkin> {
        val q = query.trim().lowercase()
        return skins.filter { skin ->
            val matchCategory = category.isNullOrBlank() || skin.category == category
            if (!matchCategory) return@filter false
            if (q.isEmpty()) return@filter true
            skin.name.lowercase().contains(q) ||
                skin.id.lowercase().contains(q) ||
                skin.category.lowercase().contains(q) ||
                skin.subtitle.lowercase().contains(q) ||
                skin.tags.any { it.lowercase().contains(q) }
        }
    }

    /** 提取有顺序的分类列表（去重，至少 1 个才值得显示筛选条）。 */
    fun categoriesOf(skins: List<Live2DSkin>): List<String> =
        skins.map { it.category }.filter { it.isNotBlank() }.distinct()

    /**
     * 解析最终应加载的皮套：
     * 角色指定 id -> 全局默认 id -> 清单标记 default -> 第一款可用皮套。
     */
    fun resolve(
        skins: List<Live2DSkin>,
        friendSkinId: String?,
        defaultSkinId: String? = null
    ): Live2DSkin? {
        if (skins.isEmpty()) return null
        if (!friendSkinId.isNullOrBlank()) {
            skins.firstOrNull { it.id == friendSkinId }?.let { return it }
        }
        if (!defaultSkinId.isNullOrBlank()) {
            skins.firstOrNull { it.id == defaultSkinId }?.let { return it }
        }
        return skins.firstOrNull { it.isDefault } ?: skins.first()
    }

    /** 在资料页 / 创建页展示可读文案。 */
    fun displayLabel(
        skins: List<Live2DSkin>,
        friendSkinId: String?,
        defaultSkinId: String? = null
    ): String {
        val defaultSkin = resolve(skins, null, defaultSkinId)
        if (friendSkinId.isNullOrBlank()) {
            return if (defaultSkin != null) "跟随默认 · ${defaultSkin.name}" else "未选择（支持导入 .vrm）"
        }
        val matched = skins.firstOrNull { it.id == friendSkinId }
        if (matched != null) return matched.name
        return if (defaultSkin != null) {
            "未知皮套（已回落：${defaultSkin.name}）"
        } else {
            friendSkinId
        }
    }

    internal fun deriveId(relativeDir: String, modelFile: String): String {
        val folder = relativeDir.substringAfterLast('/').removePrefix("model_").trim()
        if (folder.isNotEmpty() && folder != "runtime") return folder
        val parent = relativeDir.substringBeforeLast('/', "").substringAfterLast('/').removePrefix("model_").trim()
        if (parent.isNotEmpty()) return parent
        return modelFile
            .removeSuffix(".model3.json")
            .removeSuffix(".vrm")
            .ifBlank { "default" }
    }

    internal fun formatDisplayName(id: String): String =
        id.split('_', '-')
            .filter { it.isNotBlank() }
            .joinToString(" ") { part ->
                part.replaceFirstChar { ch -> if (ch.isLowerCase()) ch.titlecase() else ch.toString() }
            }
}
