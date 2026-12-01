package com.ui.agent

import android.graphics.BitmapFactory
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.core.ai.model.Live2DSkin
import com.core.ai.model.Live2DSkinCatalog
import com.ui.common.theme.UIAtelierSand
import com.ui.common.theme.UIFriendBarItemMetaColor
import com.ui.common.theme.UIFriendBarSubtitleColor
import com.ui.common.theme.UIFriendBarTagBgBlue
import com.ui.common.theme.UIFriendBarTagTextBlue
import com.ui.common.theme.UIFriendBarTitleColor
import com.ui.common.theme.UIGlassStroke
import com.ui.common.theme.UIGlassSurfaceStrong
import com.ui.common.theme.UIRadiusControl
import com.ui.common.theme.UISeparator
import com.ui.common.theme.UISheetDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 内置 Live2D 皮套选择面板（针对 20+ 内置皮套优化，支持搜索与分类筛选，仅展示应用内置资源，不提供用户上传）。
 */
@Composable
fun UILive2DSkinPickerSheet(
    skins: List<Live2DSkin>,
    currentSkinId: String?,
    defaultSkinId: String? = null,
    onDismiss: () -> Unit,
    onPick: (String?) -> Unit,
    onSetDefault: ((String) -> Unit)? = null,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf<String?>(null) }

    val categories = remember(skins) { Live2DSkinCatalog.categoriesOf(skins) }
    val effectiveCategory = if (query.isBlank()) selectedCategory else null
    val filtered = remember(skins, query, effectiveCategory) {
        Live2DSkinCatalog.search(skins, query, effectiveCategory)
    }
    val defaultSkin = remember(skins, defaultSkinId) {
        Live2DSkinCatalog.resolve(skins, null, defaultSkinId)
    }
    val showFollowDefault = query.isBlank() && effectiveCategory == null

    UISheetDialog(
        title = "选择内置皮套",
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
                text = "共 ${skins.size} 款应用内置皮套",
                fontSize = 12.sp,
                color = UIFriendBarItemMetaColor
            )
            Text(
                text = "点卡片即时切换",
                fontSize = 11.5.sp,
                color = UIFriendBarTagTextBlue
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
                    selected = isSelected,
                    isGlobalDefault = isDefault,
                    onClick = { onPick(skin.id) },
                    onSetDefault = onSetDefault?.let { setter -> { setter(skin.id) } }
                )
            }
            if (filtered.isEmpty()) {
                item(key = "__empty__", span = { GridItemSpan(maxLineSpan) }) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (skins.isEmpty()) "暂未检测到内置皮套资源" else "未找到匹配的内置皮套",
                            fontSize = 13.sp,
                            color = UIFriendBarItemMetaColor
                        )
                    }
                }
            }
        }
    }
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
    skin: Live2DSkin,
    selected: Boolean,
    isGlobalDefault: Boolean,
    onClick: () -> Unit,
    onSetDefault: (() -> Unit)?
) {
    val accentColors = remember(skin.id) { cardTintFor(skin.id) }
    val previewBitmap = rememberSkinPreviewBitmap(skin.previewPath)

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
                .height(82.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Brush.linearGradient(accentColors))
        ) {
            if (previewBitmap != null) {
                Image(
                    bitmap = previewBitmap,
                    contentDescription = skin.name,
                    contentScale = ContentScale.Crop,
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
                        .background(Color.White.copy(alpha = 0.86f))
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

            if (selected) {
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
private fun rememberSkinPreviewBitmap(previewPath: String?): ImageBitmap? {
    val context = LocalContext.current
    val state by produceState<ImageBitmap?>(initialValue = null, previewPath) {
        value = if (previewPath.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    context.assets.open("live2d/$previewPath").use { stream ->
                        BitmapFactory.decodeStream(stream)?.asImageBitmap()
                    }
                }.getOrNull()
            }
        }
    }
    return state
}

private fun cardTintFor(id: String): List<Color> {
    val palette = listOf(
        listOf(Color(0xFFE7F0FF), Color(0xFFD5E4FF)),
        listOf(Color(0xFFEAF6EE), Color(0xFFD6ECD9)),
        listOf(Color(0xFFFFF1E6), Color(0xFFFFE1CA)),
        listOf(Color(0xFFF3ECFF), Color(0xFFE4D8FF)),
        listOf(Color(0xFFE6F6F8), Color(0xFFCDECEF))
    )
    val idx = (id.hashCode() and 0x7fffffff) % palette.size
    return palette[idx]
}
