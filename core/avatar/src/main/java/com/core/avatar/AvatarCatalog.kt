package com.core.avatar

import android.content.Context
import android.content.res.AssetManager
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.util.ServiceLoader

/**
 * 统一虚拟形象目录与资产路由中心：
 * 通过 [ServiceLoader] 聚合已接入的渲染引擎模块（如 `:core:live2d`、`:core:vrm`），
 * 上层业务与 UI 不直接耦合具体引擎实现。
 */
object AvatarCatalog {

    private const val FOLDER_META_FILE = "skin.json"
    private const val MAX_SCAN_DEPTH = 5
    private val SKIP_DIRS = setOf("core", "lib")
    private val SKIP_FILE_SUFFIXES = listOf(
        ".json", ".moc3", ".png", ".webp", ".jpg", ".jpeg", ".html", ".js", ".mjs", ".txt", ".vrm"
    )
    private val PREVIEW_CANDIDATES = listOf("preview.png", "preview.webp", "preview.jpg", "icon.png")
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var cached: List<AvatarSkin>? = null

    @Volatile
    private var customProviders: List<AvatarEngineProvider>? = null

    private val _version = MutableStateFlow(0)
    /** 目录变更版本号（导入/删除本地模型或刷新目录时递增）。 */
    val version: StateFlow<Int> = _version.asStateFlow()

    private fun providers(): List<AvatarEngineProvider> {
        customProviders?.let { return it }
        return ServiceLoader.load(
            AvatarEngineProvider::class.java,
            AvatarEngineProvider::class.java.classLoader
        ).toList()
    }

    /** 供单测覆盖注册的引擎实现；传 null 恢复默认 ServiceLoader 发现。 */
    internal fun setProvidersForTest(list: List<AvatarEngineProvider>?) {
        customProviders = list
        clearCache()
    }

    fun isEngineAvailable(context: Context, engine: AvatarEngine): Boolean =
        providers().any { it.engine == engine && it.isAvailable(context) }

    fun canImport(): Boolean = providers().any { it is AvatarImportCapable }

    fun all(context: Context): List<AvatarSkin> {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val appCtx = context.applicationContext
            val allLoaded = providers().flatMap { provider ->
                runCatching { provider.loadSkins(appCtx) }.getOrDefault(emptyList())
            }
            val loaded = mergeSkins(emptyList(), allLoaded)
            cached = loaded
            return loaded
        }
    }

    fun clearCache() {
        cached = null
        _version.value = _version.value + 1
    }

    fun openAsset(context: Context, urlPath: String?): AvatarAssetStream? {
        val raw = urlPath.orEmpty()
        if (raw.isEmpty()) return null
        val appCtx = context.applicationContext
        return providers().firstOrNull { raw.startsWith(it.urlPathPrefix) }?.openAsset(appCtx, raw)
    }

    suspend fun importLocalUri(context: Context, uri: Uri): Result<AvatarSkin> {
        val importer = providers().filterIsInstance<AvatarImportCapable>().firstOrNull()
            ?: return Result.failure(IllegalStateException("未接入支持本地模型导入的渲染模块"))
        val res = importer.importLocalUri(context, uri)
        if (res.isSuccess) clearCache()
        return res
    }

    suspend fun importRemoteUrl(
        context: Context,
        rawUrl: String,
        displayNameOverride: String? = null,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<AvatarSkin> {
        val importer = providers().filterIsInstance<AvatarImportCapable>().firstOrNull()
            ?: return Result.failure(IllegalStateException("未接入支持社区下载的渲染模块"))
        val res = importer.importRemoteUrl(context, rawUrl, displayNameOverride, onProgress)
        if (res.isSuccess) clearCache()
        return res
    }

    suspend fun deleteLocalSkin(context: Context, skinId: String): Boolean {
        val deleted = providers().filterIsInstance<AvatarImportCapable>().any {
            it.deleteLocalSkin(context, skinId)
        }
        if (deleted) clearCache()
        return deleted
    }

    /** 供各引擎模块复用的标准 `skins.json` + 资产目录合并扫描工具。 */
    fun loadAssetCatalogSkins(
        assets: AssetManager,
        assetsRoot: String,
        manifestPath: String,
        modelSuffix: String,
        engine: AvatarEngine
    ): List<AvatarSkin> {
        val manifest = runCatching {
            assets.open(manifestPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrNull()?.let { parseCatalogJson(it, engine) }.orEmpty()

        val validManifest = manifest.filter { entry ->
            entry.modelPath.isNotBlank() && assetExists(assets, "$assetsRoot/${entry.modelPath}")
        }

        val discovered = ArrayList<AvatarSkin>()
        val topEntries = runCatching { assets.list(assetsRoot) }.getOrNull().orEmpty().sorted()
        for (entry in topEntries) {
            if (entry in SKIP_DIRS || entry == "." || entry == "..") continue
            scanAssetDir(
                assets = assets,
                assetsRoot = assetsRoot,
                relativeDir = entry,
                depth = 1,
                modelSuffix = modelSuffix,
                engine = engine,
                out = discovered
            )
        }
        return mergeSkins(validManifest, discovered)
    }

    private fun scanAssetDir(
        assets: AssetManager,
        assetsRoot: String,
        relativeDir: String,
        depth: Int,
        modelSuffix: String,
        engine: AvatarEngine,
        out: MutableList<AvatarSkin>
    ) {
        if (depth > MAX_SCAN_DEPTH) return
        val fullDir = "$assetsRoot/$relativeDir"
        val items = runCatching { assets.list(fullDir) }.getOrNull().orEmpty().sorted()
        if (items.isEmpty()) return

        val modelFiles = items.filter { it.endsWith(modelSuffix, ignoreCase = true) }
        if (modelFiles.isNotEmpty()) {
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
            for (modelFile in modelFiles) {
                val modelPath = "$relativeDir/$modelFile"
                val derivedId = if (modelFiles.size == 1) {
                    deriveId(relativeDir, modelFile)
                } else {
                    modelFile.removeSuffix(modelSuffix).ifBlank { deriveId(relativeDir, modelFile) }
                }
                out += AvatarSkin(
                    id = meta?.id?.takeIf { it.isNotBlank() && modelFiles.size == 1 } ?: derivedId,
                    name = meta?.name?.takeIf { it.isNotBlank() && modelFiles.size == 1 } ?: formatDisplayName(derivedId),
                    modelPath = modelPath,
                    category = meta?.category?.takeIf { it.isNotBlank() } ?: AvatarSkin.DEFAULT_CATEGORY,
                    subtitle = meta?.subtitle.orEmpty(),
                    tags = meta?.tags.orEmpty(),
                    previewPath = meta?.previewPath?.takeIf {
                        it.isNotBlank() && assetExists(assets, "$assetsRoot/$it")
                    } ?: previewFile?.let { "$relativeDir/$it" },
                    isDefault = meta?.isDefault == true && modelFiles.size == 1,
                    engine = engine,
                    isLocal = false
                )
            }
        }

        for (child in items) {
            if (child == "." || child == "..") continue
            val lowerChild = child.lowercase()
            if (SKIP_FILE_SUFFIXES.any { lowerChild.endsWith(it) }) continue
            scanAssetDir(
                assets = assets,
                assetsRoot = assetsRoot,
                relativeDir = "$relativeDir/$child",
                depth = depth + 1,
                modelSuffix = modelSuffix,
                engine = engine,
                out = out
            )
        }
    }

    fun assetExists(assets: AssetManager, path: String): Boolean =
        runCatching { assets.open(path).use { true } }.getOrDefault(false)

    fun mimeOf(path: String): String = when {
        path.endsWith(".html", ignoreCase = true) -> "text/html"
        path.endsWith(".js", ignoreCase = true) || path.endsWith(".mjs", ignoreCase = true) -> "application/javascript"
        path.endsWith(".json", ignoreCase = true) -> "application/json"
        path.endsWith(".png", ignoreCase = true) -> "image/png"
        path.endsWith(".webp", ignoreCase = true) -> "image/webp"
        path.endsWith(".jpg", ignoreCase = true) || path.endsWith(".jpeg", ignoreCase = true) -> "image/jpeg"
        else -> "application/octet-stream"
    }

    fun parseCatalogJson(raw: String, defaultEngine: AvatarEngine? = null): List<AvatarSkin> {
        val entries = runCatching {
            json.decodeFromString<List<AvatarSkinManifestEntry>>(raw)
        }.getOrElse { return emptyList() }
        return entries.mapNotNull { entry ->
            val modelPath = entry.modelPath.trim().trimStart('/')
            if (modelPath.isEmpty() || modelPath.contains("..")) return@mapNotNull null
            val id = entry.id.trim().ifEmpty {
                deriveId(modelPath.substringBeforeLast('/', ""), modelPath.substringAfterLast('/'))
            }
            AvatarSkin(
                id = id,
                name = entry.name.trim().ifEmpty { formatDisplayName(id) },
                modelPath = modelPath,
                category = entry.category.trim().ifEmpty { AvatarSkin.DEFAULT_CATEGORY },
                subtitle = entry.subtitle.trim(),
                tags = entry.tags.map { it.trim() }.filter { it.isNotEmpty() },
                previewPath = entry.previewPath?.trim()?.trimStart('/')?.takeIf { it.isNotEmpty() },
                isDefault = entry.isDefault,
                engine = defaultEngine ?: AvatarEngine.fromPath(modelPath),
                isLocal = false
            )
        }
    }

    fun parseSingleSkinJson(raw: String): AvatarSkinManifestEntry? =
        runCatching { json.decodeFromString<AvatarSkinManifestEntry>(raw) }.getOrNull()

    fun mergeSkins(
        manifest: List<AvatarSkin>,
        discovered: List<AvatarSkin>
    ): List<AvatarSkin> {
        val discoveredByPath = discovered.associateBy { it.modelPath }
        val merged = ArrayList<AvatarSkin>(manifest.size + discovered.size)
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

    fun search(
        skins: List<AvatarSkin>,
        query: String,
        category: String? = null
    ): List<AvatarSkin> {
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

    fun categoriesOf(skins: List<AvatarSkin>): List<String> =
        skins.map { it.category }.filter { it.isNotBlank() }.distinct()

    fun resolve(
        skins: List<AvatarSkin>,
        friendSkinId: String?,
        defaultSkinId: String? = null
    ): AvatarSkin? {
        if (skins.isEmpty()) return null
        if (!friendSkinId.isNullOrBlank()) {
            skins.firstOrNull { it.id == friendSkinId }?.let { return it }
        }
        if (!defaultSkinId.isNullOrBlank()) {
            skins.firstOrNull { it.id == defaultSkinId }?.let { return it }
        }
        return skins.firstOrNull { it.isDefault } ?: skins.first()
    }

    fun displayLabel(
        skins: List<AvatarSkin>,
        friendSkinId: String?,
        defaultSkinId: String? = null
    ): String {
        val defaultSkin = resolve(skins, null, defaultSkinId)
        if (friendSkinId.isNullOrBlank()) {
            return if (defaultSkin != null) "跟随默认 · ${defaultSkin.name}" else "未选择"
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
