package com.ui.agent

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.core.avatar.AvatarCatalog
import com.core.avatar.AvatarEngine
import com.core.avatar.AvatarSkin
import com.ui.agent.live2d.Live2DPreviewStore
import com.ui.common.live2d.VRM_PLAYER_URL
import com.ui.common.live2d.interceptLive2DAsset
import com.ui.common.theme.UIAtelierSand
import com.ui.common.theme.UIFriendBarItemMetaColor
import com.ui.common.theme.UIFriendBarRed
import com.ui.common.theme.UIFriendBarSubtitleColor
import com.ui.common.theme.UIFriendBarTagBgBlue
import com.ui.common.theme.UIFriendBarTagTextBlue
import com.ui.common.theme.UIFriendBarTitleColor
import com.ui.common.theme.UIGlassStroke
import com.ui.common.theme.UIGlassSurfaceStrong
import com.ui.common.theme.UIIsDarkTheme
import com.ui.common.theme.UIRadiusControl
import com.ui.common.theme.UISeparator
import com.ui.common.theme.UISheetDialog
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * 虚拟形象（Live2D / VRM）选择面板：展示应用内置形象与用户从手机导入的本地 `.vrm` 3D 模型。
 */
@Composable
fun UILive2DSkinPickerSheet(
    skins: List<AvatarSkin>,
    currentSkinId: String?,
    defaultSkinId: String? = null,
    onDismiss: () -> Unit,
    onPick: (String?) -> Unit,
    onSetDefault: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val importSupported = remember { AvatarCatalog.canImport() }
    var query by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    var importError by remember { mutableStateOf<String?>(null) }
    var showCommunityDialog by remember { mutableStateOf(false) }

    val vrmPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || importing) return@rememberLauncherForActivityResult
        importing = true
        importError = null
        scope.launch {
            val result = AvatarCatalog.importLocalUri(context, uri)
            importing = false
            result.onSuccess { imported ->
                onPick(imported.id)
            }.onFailure { err ->
                importError = err.message ?: "导入 VRM 模型失败"
            }
        }
    }

    val cachedPreviews by Live2DPreviewStore.observe().collectAsState()
    var attemptedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(skins) {
        Live2DPreviewStore.warmUp(context, skins)
    }

    val pendingSkins = remember(skins, cachedPreviews, attemptedIds) {
        skins
            .filter { it.previewPath == null && cachedPreviews[it.id] == null && it.id !in attemptedIds }
            .sortedBy { it.engine }
    }

    val categories = remember(skins) { AvatarCatalog.categoriesOf(skins) }
    val effectiveCategory = if (query.isBlank()) selectedCategory else null
    val filtered = remember(skins, query, effectiveCategory) {
        AvatarCatalog.search(skins, query, effectiveCategory)
    }
    val defaultSkin = remember(skins, defaultSkinId) {
        AvatarCatalog.resolve(skins, null, defaultSkinId)
    }
    val showFollowDefault = query.isBlank() && effectiveCategory == null

    UISheetDialog(
        title = "选择角色形象",
        onDismiss = onDismiss,
        maxHeight = 620.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "共 ${skins.size} 款可用",
                fontSize = 12.sp,
                color = UIFriendBarItemMetaColor
            )
            if (importSupported) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(UIAtelierSand)
                            .border(0.8.dp, UIGlassStroke, RoundedCornerShape(50))
                            .clickable(enabled = !importing) { showCommunityDialog = true }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CloudDownload,
                            contentDescription = null,
                            tint = UIFriendBarTitleColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "社区下载",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = UIFriendBarTitleColor
                        )
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(UIFriendBarTagBgBlue)
                            .border(0.8.dp, UIFriendBarTagTextBlue.copy(alpha = 0.35f), RoundedCornerShape(50))
                            .clickable(enabled = !importing) {
                                vrmPicker.launch(arrayOf("*/*"))
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = null,
                            tint = UIFriendBarTagTextBlue,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (importing) "导入中…" else "导入 .vrm/.zip",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = UIFriendBarTagTextBlue
                        )
                    }
                }
            }
        }

        if (!importError.isNullOrBlank()) {
            Text(
                text = importError.orEmpty(),
                fontSize = 11.5.sp,
                color = UIFriendBarRed,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .clip(RoundedCornerShape(UIRadiusControl))
                .background(UIAtelierSand)
                .border(0.8.dp, UIGlassStroke, RoundedCornerShape(UIRadiusControl))
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = UIFriendBarItemMetaColor,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = "搜索皮套名字、分类或标签",
                            fontSize = 14.sp,
                            color = UIFriendBarItemMetaColor.copy(alpha = 0.8f)
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 14.sp, color = UIFriendBarTitleColor),
                        cursorBrush = SolidColor(UIFriendBarTagTextBlue),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (query.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "清空搜索",
                        tint = UIFriendBarItemMetaColor,
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .clickable { query = "" }
                            .padding(2.dp)
                    )
                }
            }
        }

        if (categories.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    SkinCategoryChip(
                        label = "全部 ${skins.size}",
                        selected = selectedCategory == null && query.isBlank(),
                        onClick = { selectedCategory = null }
                    )
                }
                items(categories) { category ->
                    val count = remember(skins, category) { skins.count { it.category == category } }
                    SkinCategoryChip(
                        label = "$category $count",
                        selected = selectedCategory == category && query.isBlank(),
                        onClick = {
                            selectedCategory = if (selectedCategory == category) null else category
                        }
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.75.dp)
                .background(UISeparator)
        )

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (showFollowDefault && defaultSkin != null) {
                item(key = "__follow_default__", span = { GridItemSpan(maxLineSpan) }) {
                    FollowDefaultSkinRow(
                        defaultSkinName = defaultSkin.name,
                        selected = currentSkinId.isNullOrBlank(),
                        onClick = { onPick(null) }
                    )
                }
            }
            items(filtered, key = { it.id }) { skin ->
                val isSelected = skin.id == currentSkinId
                val isDefault = defaultSkin?.id == skin.id
                BuiltInSkinGridCard(
                    skin = skin,
                    cachedFilePath = cachedPreviews[skin.id],
                    selected = isSelected,
                    isGlobalDefault = isDefault,
                    onClick = { onPick(skin.id) },
                    onSetDefault = onSetDefault?.let { setter -> { setter(skin.id) } },
                    onDeleteLocal = if (skin.isLocal) {
                        {
                            scope.launch {
                                val deleted = AvatarCatalog.deleteLocalSkin(context, skin.id)
                                if (deleted) {
                                    Live2DPreviewStore.evict(context, skin.id)
                                    if (skin.id == currentSkinId) {
                                        onPick(null)
                                    }
                                }
                            }
                        }
                    } else null
                )
            }
            if (filtered.isEmpty()) {
                item(key = "__empty__", span = { GridItemSpan(maxLineSpan) }) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp, horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (skins.isEmpty()) {
                                if (importSupported) {
                                    "暂无可用形象，点击右上角「社区下载」或「导入 .vrm/.zip」加载本地 3D 模型"
                                } else {
                                    "暂无可用形象"
                                }
                            } else {
                                "未找到匹配的形象皮套"
                            },
                            fontSize = 13.sp,
                            color = UIFriendBarItemMetaColor
                        )
                    }
                }
            }
        }

        if (pendingSkins.isNotEmpty()) {
            Live2DPreviewGenerator(
                allSkins = skins,
                pendingSkins = pendingSkins,
                onSkinFinished = { id -> attemptedIds = attemptedIds + id }
            )
        }
    }

    if (showCommunityDialog) {
        CommunityVrmDownloadDialog(
            onDismiss = { showCommunityDialog = false },
            onImported = { skin ->
                showCommunityDialog = false
                onPick(skin.id)
            }
        )
    }
}

private data class CommunityVrmPreset(
    val title: String,
    val subtitle: String,
    val url: String,
    val nameOverride: String
)

private data class CommunitySiteLink(
    val title: String,
    val subtitle: String,
    val url: String
)

private val COMMUNITY_VRM_PRESETS = listOf(
    CommunityVrmPreset(
        title = "Seed-san（VirtualCast 官方示例）",
        subtitle = "VRM 0.x · VRM Public License 1.0 · 约 10.3 MB",
        url = "https://raw.githubusercontent.com/madjin/vrm-samples/master/Seed-san/vrm/Seed-san.vrm",
        nameOverride = "Seed-san"
    ),
    CommunityVrmPreset(
        title = "three-vrm 官方标准示例",
        subtitle = "VRM 1.0 · pixiv/three-vrm MIT 示例 · 约 10.3 MB",
        url = "https://raw.githubusercontent.com/pixiv/three-vrm/dev/packages/three-vrm/examples/models/VRM1_Constraint_Twist_Sample.vrm",
        nameOverride = "three-vrm 示例角色"
    )
)

private val COMMUNITY_SITE_LINKS = listOf(
    CommunitySiteLink(
        title = "VRoid Hub（可下载角色）",
        subtitle = "Pixiv 官方最大 VRM 社区，登录后可下载创作者开放的角色模型",
        url = "https://hub.vroid.com/en/models?is_downloadable=1"
    ),
    CommunitySiteLink(
        title = "BOOTH（免费 VRM 专区）",
        subtitle = "大多为 .zip 压缩包；下载后直接点「导入 .vrm/.zip」自动解压提取（请确认商品含 .vrm 文件）",
        url = "https://booth.pm/en/browse/3D%20Characters?max_price=0&tags%5B%5D=VRM"
    )
)

@Composable
private fun CommunityVrmDownloadDialog(
    onDismiss: () -> Unit,
    onImported: (AvatarSkin) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var customUrl by rememberSaveable { mutableStateOf("") }
    var downloadingLabel by remember { mutableStateOf<String?>(null) }
    var downloadedBytes by remember { mutableStateOf(0L) }
    var totalBytes by remember { mutableStateOf(-1L) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun startDownload(url: String, label: String, nameOverride: String?) {
        if (downloadingLabel != null) return
        downloadingLabel = label
        downloadedBytes = 0L
        totalBytes = -1L
        errorMsg = null
        scope.launch {
            val result = AvatarCatalog.importRemoteUrl(
                context = context,
                rawUrl = url,
                displayNameOverride = nameOverride,
                onProgress = { got, total ->
                    downloadedBytes = got
                    totalBytes = total
                }
            )
            downloadingLabel = null
            result.onSuccess { skin ->
                onImported(skin)
            }.onFailure { err ->
                errorMsg = err.message ?: "下载或解析 VRM 失败"
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (downloadingLabel == null) onDismiss() },
        title = {
            Text(
                text = "从社区下载 VRM 模型",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = UIFriendBarTitleColor
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (downloadingLabel != null) {
                    val gotMb = String.format(java.util.Locale.US, "%.1f", downloadedBytes / (1024f * 1024f))
                    val progressText = if (totalBytes > 0L) {
                        val totMb = String.format(java.util.Locale.US, "%.1f", totalBytes / (1024f * 1024f))
                        "正在下载 $downloadingLabel（$gotMb / $totMb MB）…"
                    } else {
                        "正在下载 $downloadingLabel（$gotMb MB）…"
                    }
                    Text(
                        text = progressText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = UIFriendBarTagTextBlue
                    )
                    if (totalBytes > 0L) {
                        LinearProgressIndicator(
                            progress = { (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }

                if (!errorMsg.isNullOrBlank()) {
                    Text(
                        text = errorMsg.orEmpty(),
                        fontSize = 11.5.sp,
                        color = UIFriendBarRed
                    )
                }

                Text(
                    text = "开源示例一键直装",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = UIFriendBarItemMetaColor
                )

                COMMUNITY_VRM_PRESETS.forEach { preset ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(UIAtelierSand)
                            .border(0.8.dp, UIGlassStroke, RoundedCornerShape(12.dp))
                            .clickable(enabled = downloadingLabel == null) {
                                startDownload(preset.url, preset.nameOverride, preset.nameOverride)
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = preset.title,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = UIFriendBarTitleColor
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = preset.subtitle,
                                fontSize = 11.sp,
                                color = UIFriendBarItemMetaColor
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.Outlined.CloudDownload,
                            contentDescription = "下载",
                            tint = UIFriendBarTagTextBlue,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Text(
                    text = "或粘贴社区 .vrm / .zip 直链（HTTPS）",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = UIFriendBarItemMetaColor
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(UIAtelierSand)
                            .border(0.8.dp, UIGlassStroke, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 9.dp)
                    ) {
                        if (customUrl.isEmpty()) {
                            Text(
                                text = "https://.../avatar.vrm",
                                fontSize = 12.5.sp,
                                color = UIFriendBarItemMetaColor.copy(alpha = 0.75f)
                            )
                        }
                        BasicTextField(
                            value = customUrl,
                            onValueChange = { customUrl = it },
                            singleLine = true,
                            enabled = downloadingLabel == null,
                            textStyle = TextStyle(fontSize = 12.5.sp, color = UIFriendBarTitleColor),
                            cursorBrush = SolidColor(UIFriendBarTagTextBlue),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(UIFriendBarTagBgBlue)
                            .clickable(enabled = downloadingLabel == null && customUrl.isNotBlank()) {
                                startDownload(customUrl, "自定义模型", null)
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = "下载",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = UIFriendBarTagTextBlue
                        )
                    }
                }

                Text(
                    text = "前往社区浏览下载后点「导入 .vrm」",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = UIFriendBarItemMetaColor
                )

                COMMUNITY_SITE_LINKS.forEach { site ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(UIGlassSurfaceStrong)
                            .border(0.8.dp, UIGlassStroke, RoundedCornerShape(12.dp))
                            .clickable {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(site.url))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = site.title,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = UIFriendBarTitleColor
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = site.subtitle,
                                fontSize = 11.sp,
                                color = UIFriendBarItemMetaColor
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "在浏览器打开",
                            tint = UIFriendBarItemMetaColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = downloadingLabel == null,
                onClick = onDismiss
            ) {
                Text("关闭")
            }
        }
    )
}

@Composable
private fun SkinCategoryChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) UIFriendBarTagBgBlue else UIAtelierSand)
            .border(
                width = 0.8.dp,
                color = if (selected) UIFriendBarTagTextBlue.copy(alpha = 0.45f) else UIGlassStroke,
                shape = RoundedCornerShape(50)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) UIFriendBarTagTextBlue else UIFriendBarSubtitleColor,
            maxLines = 1
        )
    }
}

@Composable
private fun FollowDefaultSkinRow(
    defaultSkinName: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) UIFriendBarTagBgBlue.copy(alpha = 0.55f) else UIAtelierSand)
            .border(
                width = if (selected) 1.2.dp else 0.8.dp,
                color = if (selected) UIFriendBarTagTextBlue else UIGlassStroke,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "跟随默认皮套",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) UIFriendBarTagTextBlue else UIFriendBarTitleColor
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "当前默认：$defaultSkinName",
                fontSize = 11.5.sp,
                color = UIFriendBarItemMetaColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (selected) {
            SelectedCheckBadge()
        }
    }
}

@Composable
private fun BuiltInSkinGridCard(
    skin: AvatarSkin,
    cachedFilePath: String?,
    selected: Boolean,
    isGlobalDefault: Boolean,
    onClick: () -> Unit,
    onSetDefault: (() -> Unit)?,
    onDeleteLocal: (() -> Unit)? = null
) {
    val isDark = UIIsDarkTheme
    val accentColors = remember(skin.id, isDark) { cardTintFor(skin.id, isDark) }
    val previewBitmap = rememberSkinPreviewBitmap(skin.engine, skin.previewPath, cachedFilePath)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) UIFriendBarTagBgBlue.copy(alpha = 0.40f) else UIGlassSurfaceStrong)
            .border(
                width = if (selected) 1.4.dp else 0.8.dp,
                color = if (selected) UIFriendBarTagTextBlue else UIGlassStroke,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(10.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(124.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Brush.linearGradient(accentColors))
        ) {
            if (previewBitmap != null) {
                Image(
                    bitmap = previewBitmap,
                    contentDescription = skin.name,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.BottomCenter,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = skin.name.firstOrNull()?.uppercase() ?: "L",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = UIFriendBarTagTextBlue.copy(alpha = 0.72f),
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            if (skin.category.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            if (isDark) Color(0xCC161829) else Color.White.copy(alpha = 0.88f)
                        )
                        .border(0.6.dp, UIGlassStroke, RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = skin.category,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = UIFriendBarTitleColor
                    )
                }
            }

            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                ) {
                    SelectedCheckBadge()
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Text(
            text = skin.name,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) UIFriendBarTagTextBlue else UIFriendBarTitleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        val secondary = skin.subtitle.ifBlank {
            skin.tags.take(3).joinToString(" · ").ifBlank { skin.id }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = secondary,
            fontSize = 11.sp,
            color = UIFriendBarItemMetaColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isGlobalDefault) {
                Text(
                    text = "全局默认",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = UIFriendBarTagTextBlue
                )
            } else if (onSetDefault != null) {
                Text(
                    text = "设为默认",
                    fontSize = 10.sp,
                    color = UIFriendBarSubtitleColor,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(UIAtelierSand)
                        .clickable(onClick = onSetDefault)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            } else {
                Spacer(Modifier.width(1.dp))
            }

            if (onDeleteLocal != null) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "删除本地模型",
                    tint = UIFriendBarItemMetaColor,
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDeleteLocal)
                        .padding(1.dp)
                )
            } else if (selected) {
                Text(
                    text = "使用中",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = UIFriendBarTagTextBlue
                )
            }
        }
    }
}

@Composable
private fun SelectedCheckBadge() {
    Box(
        modifier = Modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(UIFriendBarTagTextBlue),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.Check,
            contentDescription = "已选中",
            tint = Color.White,
            modifier = Modifier.size(13.dp)
        )
    }
}

@Composable
private fun rememberSkinPreviewBitmap(
    engine: AvatarEngine,
    assetPreviewPath: String?,
    cachedFilePath: String?
): ImageBitmap? {
    val context = LocalContext.current
    val state by produceState<ImageBitmap?>(
        initialValue = null,
        engine,
        assetPreviewPath,
        cachedFilePath
    ) {
        value = withContext(Dispatchers.IO) {
            val assetRoot = if (engine == AvatarEngine.VRM) "vrm" else "live2d"
            val fromAsset = assetPreviewPath?.takeIf { it.isNotBlank() }?.let { rel ->
                runCatching {
                    context.assets.open("$assetRoot/$rel").use { stream ->
                        BitmapFactory.decodeStream(stream)?.asImageBitmap()
                    }
                }.getOrNull()
            }
            fromAsset ?: cachedFilePath?.takeIf { it.isNotBlank() }?.let { path ->
                runCatching {
                    BitmapFactory.decodeFile(path)?.asImageBitmap()
                }.getOrNull()
            }
        }
    }
    return state
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun Live2DPreviewGenerator(
    allSkins: List<AvatarSkin>,
    pendingSkins: List<AvatarSkin>,
    onSkinFinished: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var ready by remember { mutableStateOf(false) }
    var activeEngine by remember { mutableStateOf(pendingSkins.firstOrNull()?.engine ?: AvatarEngine.LIVE2D) }
    var activeSignal by remember { mutableStateOf<CompletableDeferred<Unit>?>(null) }
    val latestSkins by rememberUpdatedState(allSkins)
    val latestOnFinished by rememberUpdatedState(onSkinFinished)

    val bridge = remember {
        object {
            @JavascriptInterface
            fun onReady() {
                mainHandler.post { ready = true }
            }

            @JavascriptInterface
            fun onSnapshot(skinId: String, dataUrl: String) {
                val skin = latestSkins.firstOrNull { it.id == skinId }
                scope.launch {
                    if (skin != null) {
                        Live2DPreviewStore.saveSnapshot(context, skin, dataUrl)
                    }
                    mainHandler.post {
                        activeSignal?.complete(Unit)
                    }
                }
            }

            @JavascriptInterface
            fun onSnapshotError(skinId: String, message: String?) {
                android.util.Log.d("Live2DPreview", "snapshot error $skinId: $message")
                mainHandler.post { activeSignal?.complete(Unit) }
            }
        }
    }

    LaunchedEffect(ready, pendingSkins.firstOrNull()?.id) {
        val target = pendingSkins.firstOrNull() ?: return@LaunchedEffect
        val view = webView ?: return@LaunchedEffect
        if (target.engine != activeEngine) {
            ready = false
            activeEngine = target.engine
            val nextUrl = if (target.engine == AvatarEngine.VRM) "$VRM_PLAYER_URL?mode=preview" else "$LIVE2D_PLAYER_URL?mode=preview"
            view.loadUrl(nextUrl)
            return@LaunchedEffect
        }
        if (!ready) return@LaunchedEffect
        val deferred = CompletableDeferred<Unit>()
        activeSignal = deferred
        val idArg = JSONObject.quote(target.id)
        val pathArg = JSONObject.quote(target.modelPath)
        view.evaluateJavascript(
            "window.__live2dCapture && window.__live2dCapture($idArg, $pathArg)",
            null
        )
        withTimeoutOrNull(8000L) { deferred.await() }
        if (activeSignal === deferred) activeSignal = null
        latestOnFinished(target.id)
    }

    Box(
        modifier = Modifier
            .size(2.dp)
            .alpha(0.01f)
            .clipToBounds()
    ) {
        AndroidView(
            modifier = Modifier.requiredSize(220.dp),
            factory = { ctx ->
                val initialEngine = pendingSkins.firstOrNull()?.engine ?: AvatarEngine.LIVE2D
                activeEngine = initialEngine
                val initialUrl = if (initialEngine == AvatarEngine.VRM) {
                    "$VRM_PLAYER_URL?mode=preview"
                } else {
                    "$LIVE2D_PLAYER_URL?mode=preview"
                }
                WebView(ctx).apply {
                    setBackgroundColor(AndroidColor.TRANSPARENT)
                    setLayerType(WebView.LAYER_TYPE_HARDWARE, null)
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        allowFileAccess = false
                        allowContentAccess = false
                        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        cacheMode = WebSettings.LOAD_NO_CACHE
                    }
                    addJavascriptInterface(bridge, "AndroidLive2DPreview")
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView,
                            request: WebResourceRequest
                        ): Boolean = true

                        override fun shouldInterceptRequest(
                            view: WebView,
                            request: WebResourceRequest
                        ): WebResourceResponse = interceptLive2DAsset(ctx, request)

                        override fun onPageFinished(view: WebView, url: String?) {
                            super.onPageFinished(view, url)
                            view.evaluateJavascript(PREVIEW_BRIDGE_JS, null)
                        }
                    }
                    loadUrl(initialUrl)
                }.also { webView = it }
            },
            onRelease = { view ->
                if (webView === view) webView = null
                runCatching { view.evaluateJavascript("window.__live2dDestroy && window.__live2dDestroy()", null) }
                view.destroy()
            }
        )
    }
}

private const val PREVIEW_BRIDGE_JS = """
(function () {
  if (!window.AndroidLive2DPreview) return;
  window.__live2dPreviewReady = function () {
    try { window.AndroidLive2DPreview.onReady(); } catch (e) {}
  };
  window.__live2dSnapshot = function (id, dataUrl) {
    try { window.AndroidLive2DPreview.onSnapshot(String(id), String(dataUrl)); } catch (e) {}
  };
  window.__live2dSnapshotError = function (id, msg) {
    try { window.AndroidLive2DPreview.onSnapshotError(String(id), String(msg || "")); } catch (e) {}
  };
  if (window.__live2dPreviewReadyFlag) {
    try { window.AndroidLive2DPreview.onReady(); } catch (e) {}
  }
})();
"""

private fun cardTintFor(id: String, isDark: Boolean): List<Color> {
    val palette = if (isDark) {
        listOf(
            listOf(Color(0xFF212642), Color(0xFF171B30)),
            listOf(Color(0xFF1E2B3A), Color(0xFF151E2B)),
            listOf(Color(0xFF2B223C), Color(0xFF1D162B)),
            listOf(Color(0xFF262442), Color(0xFF1A182E)),
            listOf(Color(0xFF1C2C38), Color(0xFF142029))
        )
    } else {
        listOf(
            listOf(Color(0xFFE7F0FF), Color(0xFFD5E4FF)),
            listOf(Color(0xFFEAF6EE), Color(0xFFD6ECD9)),
            listOf(Color(0xFFFFF1E6), Color(0xFFFFE1CA)),
            listOf(Color(0xFFF3ECFF), Color(0xFFE4D8FF)),
            listOf(Color(0xFFE6F6F8), Color(0xFFCDECEF))
        )
    }
    val idx = (id.hashCode() and 0x7fffffff) % palette.size
    return palette[idx]
}
