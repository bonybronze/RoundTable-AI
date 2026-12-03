package com.core.ai.model

import android.content.Context
import android.content.res.AssetManager
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 一套内置 Live2D 皮套的描述。
 *
 * 所有皮套都打包在 `assets/live2d/` 下，不接受用户外部导入：
 * 后续扩充到 20+ 款时，只需往 `assets/live2d/` 放入模型目录（可选配 `skins.json` 或目录内 `skin.json` / `preview.png`），
 * 目录索引会自动合并并展示在选择器里。
 */
data class Live2DSkin(
    val id: String,
    val name: String,
    val modelPath: String,
    val category: String = DEFAULT_CATEGORY,
    val subtitle: String = "",
    val tags: List<String> = emptyList(),
    /** 相对于 `assets/live2d/` 的缩略图路径（可选），为空时 UI 渲染名称徽章。 */
    val previewPath: String? = null,
    val isDefault: Boolean = false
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
    private const val CORE_JS_PATH = "$ASSETS_ROOT/core/live2dcubismcore.min.js"
    private const val MANIFEST_PATH = "$ASSETS_ROOT/skins.json"
    private const val FOLDER_META_FILE = "skin.json"
    private val SKIP_DIRS = setOf("core", "lib")
    private val PREVIEW_CANDIDATES = listOf("preview.png", "preview.webp", "preview.jpg", "icon.png")

    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var cached: List<Live2DSkin>? = null

    /**
     * 检查专有运行时 `live2dcubismcore.min.js` 是否已打包进 APK assets。
     * GitHub 源码仓库默认不包含该文件；缺失时退回纯文本模式而不展示空白 WebView。
     */
    fun isCoreAvailable(context: Context): Boolean =
        assetExists(context.applicationContext.assets, CORE_JS_PATH)

    /**
     * 读取应用内置皮套目录（线程安全缓存一次）。
     * 应在 IO 线程调用；首次扫描后常驻内存，界面切换零开销。
     */
    fun all(context: Context): List<Live2DSkin> {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val loaded = loadFromAssets(context.applicationContext.assets)
            cached = loaded
            return loaded
        }
    }

    /** 清空缓存（测试或热刷新目录时使用）。 */
    fun clearCache() {
        cached = null
    }

    internal fun loadFromAssets(assets: AssetManager): List<Live2DSkin> {
        if (!assetExists(assets, CORE_JS_PATH)) return emptyList()
        val manifest = runCatching {
            assets.open(MANIFEST_PATH).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrNull()?.let(::parseCatalogJson).orEmpty()

        val validManifest = manifest.filter { entry ->
            entry.modelPath.isNotBlank() && assetExists(assets, "$ASSETS_ROOT/${entry.modelPath}")
        }

        val discovered = discoverSkinFolders(assets)
        return mergeSkins(validManifest, discovered)
    }

    private fun discoverSkinFolders(assets: AssetManager): List<Live2DSkin> {
        val result = ArrayList<Live2DSkin>()
        val topEntries = runCatching { assets.list(ASSETS_ROOT) }.getOrNull().orEmpty().sorted()
        for (entry in topEntries) {
            if (entry in SKIP_DIRS || entry.contains('.')) continue
            scanDir(assets, relativeDir = entry, depth = 1, out = result)
        }
        return result
    }

    private fun scanDir(
        assets: AssetManager,
        relativeDir: String,
        depth: Int,
        out: MutableList<Live2DSkin>
    ) {
        if (depth > 3) return
        val fullDir = "$ASSETS_ROOT/$relativeDir"
        val items = runCatching { assets.list(fullDir) }.getOrNull().orEmpty().sorted()
        if (items.isEmpty()) return

        val modelFile = items.firstOrNull { it.endsWith(".model3.json", ignoreCase = true) }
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
                    it.isNotBlank() && assetExists(assets, "$ASSETS_ROOT/$it")
                } ?: previewFile?.let { "$relativeDir/$it" },
                isDefault = meta?.isDefault == true
            )
            return
        }

        for (child in items) {
            if (child.contains('.')) continue
            scanDir(assets, relativeDir = "$relativeDir/$child", depth = depth + 1, out = out)
        }
    }

    private fun assetExists(assets: AssetManager, path: String): Boolean =
        runCatching { assets.open(path).use { true } }.getOrDefault(false)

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
                isDefault = entry.isDefault
            )
        }
    }

    private fun parseSingleSkinJson(raw: String): Live2DSkinManifestEntry? =
        runCatching { json.decodeFromString<Live2DSkinManifestEntry>(raw) }.getOrNull()

    /**
     * 合并清单元数据与目录自动扫描结果：
     * 清单条目排在前面并决定展示名称、分类、标签；仅靠目录扫描到的模型补在后面，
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
                uniqueId = item.modelPath.replace('/', '_').removeSuffix(".model3.json")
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
     * 角色指定 id（命中内置目录） -> 全局默认 id -> 清单标记 default -> 第一款可用皮套。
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
            return if (defaultSkin != null) "跟随默认 · ${defaultSkin.name}" else "跟随默认"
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
        return modelFile.removeSuffix(".model3.json").ifBlank { "default" }
    }

    internal fun formatDisplayName(id: String): String =
        id.split('_', '-')
            .filter { it.isNotBlank() }
            .joinToString(" ") { part ->
                part.replaceFirstChar { ch -> if (ch.isLowerCase()) ch.titlecase() else ch.toString() }
            }
            .ifBlank { id }
}
