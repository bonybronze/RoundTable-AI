package com.core.avatar

import android.content.Context
import android.net.Uri
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.InputStream

/** 虚拟形象渲染引擎类型。 */
enum class AvatarEngine {
    LIVE2D,
    VRM;

    companion object {
        fun fromPath(path: String?): AvatarEngine =
            if (path != null && path.trim().endsWith(".vrm", ignoreCase = true)) VRM else LIVE2D
    }
}

/** 通用虚拟形象皮套描述（引擎无关：统一承载 Live2D 与 VRM 模型）。 */
data class AvatarSkin(
    val id: String,
    val name: String,
    val modelPath: String,
    val category: String = DEFAULT_CATEGORY,
    val subtitle: String = "",
    val tags: List<String> = emptyList(),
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
data class AvatarSkinManifestEntry(
    val id: String = "",
    val name: String = "",
    val modelPath: String = "",
    val category: String = AvatarSkin.DEFAULT_CATEGORY,
    val subtitle: String = "",
    val tags: List<String> = emptyList(),
    val previewPath: String? = null,
    @SerialName("default")
    val isDefault: Boolean = false
)

/** WebView 请求拦截对应的离线资产响应载体。 */
data class AvatarAssetStream(
    val mimeType: String,
    val encoding: String? = null,
    val stream: InputStream
)

/**
 * 渲染引擎扩展点：由 `:core:live2d`、`:core:vrm` 等独立模块实现并通过 `ServiceLoader` 注册。
 * 移除对应模块依赖即可在编译期彻底裁剪对应能力与资产。
 */
interface AvatarEngineProvider {
    val engine: AvatarEngine
    val urlPathPrefix: String
    val assetRootDir: String
    fun isAvailable(context: Context): Boolean
    fun loadSkins(context: Context): List<AvatarSkin>
    fun openAsset(context: Context, urlPath: String): AvatarAssetStream?
}

/** 支持运行期导入本地 `.vrm`/`.zip` 或社区 HTTPS 下载的可选引擎能力接口。 */
interface AvatarImportCapable {
    suspend fun importLocalUri(context: Context, uri: Uri): Result<AvatarSkin>
    suspend fun importRemoteUrl(
        context: Context,
        rawUrl: String,
        displayNameOverride: String? = null,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<AvatarSkin>
    suspend fun deleteLocalSkin(context: Context, skinId: String): Boolean
}
