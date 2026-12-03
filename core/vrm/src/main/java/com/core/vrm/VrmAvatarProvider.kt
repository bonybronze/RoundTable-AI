package com.core.vrm

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.core.avatar.AvatarAssetStream
import com.core.avatar.AvatarCatalog
import com.core.avatar.AvatarEngine
import com.core.avatar.AvatarEngineProvider
import com.core.avatar.AvatarImportCapable
import com.core.avatar.AvatarSkin
import com.core.avatar.AvatarSkinManifestEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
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

/**
 * VRM 3D 引擎扩展模块实现：
 * 打包纯 MIT `Three.js` + `@pixiv/three-vrm` 离线播放器，并支持本地 `.vrm`/`.zip` 导入与 HTTPS 社区直链下载。
 */
class VrmAvatarProvider : AvatarEngineProvider, AvatarImportCapable {

    override val engine: AvatarEngine = AvatarEngine.VRM
    override val urlPathPrefix: String = URL_PREFIX
    override val assetRootDir: String = ASSETS_ROOT

    override fun isAvailable(context: Context): Boolean = true

    override fun loadSkins(context: Context): List<AvatarSkin> {
        val appCtx = context.applicationContext
        val assetSkins = AvatarCatalog.loadAssetCatalogSkins(
            assets = appCtx.assets,
            assetsRoot = ASSETS_ROOT,
            manifestPath = MANIFEST_PATH,
            modelSuffix = ".vrm",
            engine = AvatarEngine.VRM
        )
        val localSkins = loadLocalVrms(localVrmRoot(appCtx))
        return AvatarCatalog.mergeSkins(assetSkins, localSkins)
    }

    override fun openAsset(context: Context, urlPath: String): AvatarAssetStream? {
        if (!urlPath.startsWith(URL_PREFIX)) return null
        val relative = urlPath.removePrefix(URL_PREFIX).trimStart('/')
        if (relative.isEmpty() || relative.contains("..")) return null
        if (relative.startsWith(LOCAL_PATH_PREFIX)) {
            val file = localVrmFile(context, relative) ?: return null
            return runCatching {
                AvatarAssetStream(
                    mimeType = AvatarCatalog.mimeOf(relative),
                    encoding = null,
                    stream = file.inputStream()
                )
            }.getOrNull()
        }
        val mime = AvatarCatalog.mimeOf(relative)
        val encoding = if (mime.startsWith("text/") || mime.endsWith("javascript") || mime.endsWith("json")) {
            "UTF-8"
        } else {
            null
        }
        return runCatching {
            AvatarAssetStream(
                mimeType = mime,
                encoding = encoding,
                stream = context.applicationContext.assets.open("$ASSETS_ROOT/$relative")
            )
        }.getOrNull()
    }

    override suspend fun importLocalUri(context: Context, uri: Uri): Result<AvatarSkin> =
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

    override suspend fun importRemoteUrl(
        context: Context,
        rawUrl: String,
        displayNameOverride: String?,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<AvatarSkin> =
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

    override suspend fun deleteLocalSkin(context: Context, skinId: String): Boolean =
        withContext(Dispatchers.IO) {
            if (!isSafeSingleSegment(skinId)) return@withContext false
            val appCtx = context.applicationContext
            val root = localVrmRoot(appCtx).canonicalFile
            val targetDir = File(root, skinId).canonicalFile
            if (!targetDir.path.startsWith(root.path + File.separator) || !targetDir.isDirectory) {
                return@withContext false
            }
            targetDir.deleteRecursively()
        }

    companion object {
        private const val URL_PREFIX = "/vrm/"
        private const val ASSETS_ROOT = "vrm"
        private const val MANIFEST_PATH = "$ASSETS_ROOT/skins.json"
        private const val FOLDER_META_FILE = "skin.json"
        private const val LOCAL_VRM_DIR = "vrm_models"
        private const val LOCAL_PATH_PREFIX = "local/"
        private const val LOCAL_VRM_FILENAME = "avatar.vrm"
        private const val MAX_LOCAL_VRM_MB = 500
        private const val MAX_LOCAL_VRM_BYTES = MAX_LOCAL_VRM_MB.toLong() * 1024L * 1024L
        private const val MAX_VRM_PER_ZIP = 6

        private val json = Json { ignoreUnknownKeys = true }
        private val localImportSeq = AtomicInteger(0)

        fun localVrmRoot(context: Context): File =
            File(context.applicationContext.filesDir, LOCAL_VRM_DIR)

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

        internal fun loadLocalVrms(root: File): List<AvatarSkin> {
            if (!root.isDirectory) return emptyList()
            val dirs = root.listFiles()
                ?.filter { it.isDirectory && isSafeSingleSegment(it.name) }
                ?.sortedByDescending { it.lastModified() }
                ?: return emptyList()
            val out = ArrayList<AvatarSkin>(dirs.size)
            for (dir in dirs) {
                val vrmFile = File(dir, LOCAL_VRM_FILENAME).takeIf { it.isFile }
                    ?: dir.listFiles()?.firstOrNull { it.isFile && it.name.endsWith(".vrm", ignoreCase = true) }
                    ?: continue
                val modelPath = "$LOCAL_PATH_PREFIX${dir.name}/${vrmFile.name}"
                val metaFile = File(dir, FOLDER_META_FILE)
                val meta = if (metaFile.isFile) {
                    runCatching { AvatarCatalog.parseSingleSkinJson(metaFile.readText(Charsets.UTF_8)) }.getOrNull()
                } else {
                    null
                }
                out += AvatarSkin(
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

        internal suspend fun copyStreamToFile(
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
            root: File,
            tmpFile: File,
            rawFileName: String,
            fallbackSourceLabel: String,
            nameOverride: String?
        ): List<AvatarSkin> {
            return if (isZipFile(tmpFile) || rawFileName.endsWith(".zip", ignoreCase = true)) {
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
        }

        internal fun extractVrmsFromZip(
            zipFile: File,
            root: File,
            fallbackSourceLabel: String,
            nameOverride: String? = null
        ): List<AvatarSkin> {
            if (!root.exists()) root.mkdirs()
            val imported = ArrayList<AvatarSkin>()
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
                        val extractedTmp = File(
                            root,
                            "zip_entry_${System.currentTimeMillis()}_${localImportSeq.incrementAndGet()}.tmp"
                        )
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
        ): AvatarSkin {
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
            val entry = AvatarSkinManifestEntry(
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
            return AvatarSkin(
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
    }
}
