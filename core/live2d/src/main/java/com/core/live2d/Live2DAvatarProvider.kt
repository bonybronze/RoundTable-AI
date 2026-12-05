package com.core.live2d

import android.content.Context
import com.core.avatar.AvatarAssetStream
import com.core.avatar.AvatarCatalog
import com.core.avatar.AvatarEngine
import com.core.avatar.AvatarEngineProvider
import com.core.avatar.AvatarSkin

/**
 * Live2D 引擎扩展模块实现：
 * 仅当专有运行时 `live2d/core/live2dcubismcore.min.js` 已打入 APK 时返回可用皮套与离线资产。
 */
class Live2DAvatarProvider : AvatarEngineProvider {

    override val engine: AvatarEngine = AvatarEngine.LIVE2D
    override val urlPathPrefix: String = URL_PREFIX
    override val assetRootDir: String = ASSETS_ROOT

    override fun isAvailable(context: Context): Boolean =
        AvatarCatalog.assetExists(context.applicationContext.assets, CORE_JS_PATH)

    override fun loadSkins(context: Context): List<AvatarSkin> {
        val assets = context.applicationContext.assets
        if (!AvatarCatalog.assetExists(assets, CORE_JS_PATH)) return emptyList()
        return AvatarCatalog.loadAssetCatalogSkins(
            assets = assets,
            assetsRoot = ASSETS_ROOT,
            manifestPath = MANIFEST_PATH,
            modelSuffix = ".model3.json",
            engine = AvatarEngine.LIVE2D
        )
    }

    override fun openAsset(context: Context, urlPath: String): AvatarAssetStream? {
        if (!urlPath.startsWith(URL_PREFIX)) return null
        val relative = urlPath.removePrefix(URL_PREFIX).trimStart('/')
        if (relative.isEmpty() || relative.contains('\\')) return null
        val segments = relative.split('/')
        if (segments.any { it.isEmpty() || it == "." || it == ".." }) return null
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

    companion object {
        private const val URL_PREFIX = "/live2d/"
        private const val ASSETS_ROOT = "live2d"
        private const val CORE_JS_PATH = "$ASSETS_ROOT/core/live2dcubismcore.min.js"
        private const val MANIFEST_PATH = "$ASSETS_ROOT/skins.json"
    }
}
