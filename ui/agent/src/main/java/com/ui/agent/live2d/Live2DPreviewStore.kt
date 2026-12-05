package com.ui.agent.live2d

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Base64
import com.core.avatar.AvatarSkin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 缓存由播放器自动抓拍的内置皮套半身预览图（`cacheDir/live2d_previews`）。
 *
 * 20+ 套内置 Live2D 资源通常不会自带单独的 `preview.png`；如果直接退回字母占位符，
 * 选择面板里就看不到角色长什么样。这里把渲染器拍出的透明半身像按「skinId + app 更新时间戳」
 * 存进缓存目录，覆盖安装新版本后自动失效重拍。
 */
object Live2DPreviewStore {

    private const val DIR_NAME = "live2d_previews"
    private val _paths = MutableStateFlow<Map<String, String>>(emptyMap())
    private var loadedStamp: String? = null

    fun observe(): StateFlow<Map<String, String>> = _paths.asStateFlow()

    suspend fun warmUp(context: Context, skins: List<AvatarSkin>) {
        val appCtx = context.applicationContext
        val stamp = buildStamp(appCtx)
        withContext(Dispatchers.IO) {
            val dir = File(appCtx.cacheDir, DIR_NAME)
            if (!dir.exists()) dir.mkdirs()
            if (loadedStamp == stamp && _paths.value.isNotEmpty()) return@withContext

            val found = LinkedHashMap<String, String>()
            for (skin in skins) {
                val target = fileFor(dir, skin, stamp)
                if (target.isFile && target.length() > 0L) {
                    found[skin.id] = target.absolutePath
                }
            }
            loadedStamp = stamp
            _paths.value = found
        }
    }

    suspend fun saveSnapshot(
        context: Context,
        skin: AvatarSkin,
        dataUrl: String
    ): String? {
        val encoded = dataUrl.substringAfter("base64,", "").trim()
        if (encoded.isEmpty()) return null
        val bytes = runCatching { Base64.decode(encoded, Base64.DEFAULT) }.getOrNull() ?: return null
        if (bytes.isEmpty()) return null

        val appCtx = context.applicationContext
        val stamp = buildStamp(appCtx)
        return withContext(Dispatchers.IO) {
            val check = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withContext null
            val valid = check.width > 0 && check.height > 0
            check.recycle()
            if (!valid) return@withContext null

            val dir = File(appCtx.cacheDir, DIR_NAME)
            if (!dir.exists()) dir.mkdirs()

            val safePrefix = "${sanitize(skin.id)}_"
            dir.listFiles()?.forEach { old ->
                if (old.name.startsWith(safePrefix)) old.delete()
            }

            val out = fileFor(dir, skin, stamp)
            val tmp = File(dir, "${out.name}.tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(out)) {
                out.writeBytes(bytes)
                tmp.delete()
            }
            _paths.update { it + (skin.id to out.absolutePath) }
            out.absolutePath
        }
    }

    /** 清理指定皮套在缓存目录中的预览缩略图（本地模型删除时顺手回收）。 */
    suspend fun evict(context: Context, skinId: String) {
        val appCtx = context.applicationContext
        withContext(Dispatchers.IO) {
            val dir = File(appCtx.cacheDir, DIR_NAME)
            val safePrefix = "${sanitize(skinId)}_"
            if (dir.isDirectory) {
                dir.listFiles()?.forEach { old ->
                    if (old.name.startsWith(safePrefix)) old.delete()
                }
            }
            _paths.update { it - skinId }
        }
    }

    internal fun sanitize(id: String): String {
        val prefix = id.replace(Regex("[^a-zA-Z0-9-]"), "")
            .ifBlank { "skin" }
            .take(24)
        val hex = id.hashCode().toUInt().toString(16).padStart(8, '0')
        return "${prefix}_$hex"
    }

    private fun fileFor(dir: File, skin: AvatarSkin, stamp: String): File {
        val key = Integer.toHexString(("${skin.modelPath}|$stamp").hashCode())
        return File(dir, "${sanitize(skin.id)}_$key.png")
    }

    private fun buildStamp(context: Context): String = runCatching {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, 0)
        }
        "${info.lastUpdateTime}"
    }.getOrDefault("0")
}
