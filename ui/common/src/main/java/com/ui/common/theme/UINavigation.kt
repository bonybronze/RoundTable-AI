package com.ui.common.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ui.common.UIAvatar
import com.ui.common.pageInsetsBottom

/** 一级页面底部预留空间，避免列表末尾被悬浮底栏遮挡。 */
val UIFloatingBottomBarHeight = 92.dp

data class UIBottomNavItem(
    val key: String,
    val label: String,
    val icon: ImageVector,
)

data class UIUnderlineTabItem(
    val key: String,
    val label: String,
    val count: Int? = null,
)

/**
 * 底部悬浮玻璃导航栏 + 中央朱砂微光 `+` 主按钮。
 *
 * 4 个一级页面图标分居两侧，正中放唯一主新建入口，彻底告别页面内重复的 `+ 新建` 按钮。
 */
@Composable
fun UIFloatingBottomBar(
    items: List<UIBottomNavItem>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    onCenterAction: () -> Unit,
    modifier: Modifier = Modifier,
    centerContentDescription: String = "新建",
) {
    val leftItems = items.take(2)
    val rightItems = items.drop(2).take(2)
    val bottomFade = UIGradientBottom

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        bottomFade.copy(alpha = 0.72f),
                        bottomFade.copy(alpha = 0.96f)
                    )
                )
            )
            .pageInsetsBottom()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            leftItems.forEach { item ->
                BottomNavOrb(
                    item = item,
                    selected = item.key == selectedKey,
                    onClick = { onSelect(item.key) }
                )
            }

            CenterActionOrb(
                contentDescription = centerContentDescription,
                onClick = onCenterAction
            )

            rightItems.forEach { item ->
                BottomNavOrb(
                    item = item,
                    selected = item.key == selectedKey,
                    onClick = { onSelect(item.key) }
                )
            }
        }
    }
}

@Composable
private fun BottomNavOrb(
    item: UIBottomNavItem,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    val bgColor by animateColorAsState(
        targetValue = if (selected) {
            UIFriendBarTagBgBlue.copy(alpha = if (UIIsDarkTheme) 0.92f else 0.96f)
        } else {
            UIGlassSurfaceStrong.copy(alpha = if (UIIsDarkTheme) 0.78f else 0.88f)
        },
        animationSpec = tween(180),
        label = "navOrbBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) UIFriendBarTagTextBlue.copy(alpha = 0.45f) else UIGlassStroke,
        animationSpec = tween(180),
        label = "navOrbBorder"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) UIFriendBarTagTextBlue else UIFriendBarItemMetaColor,
        animationSpec = tween(180),
        label = "navOrbContent"
    )

    Column(
        modifier = Modifier
            .width(56.dp)
            .shadow(
                elevation = if (selected) 8.dp else 3.dp,
                shape = shape,
                clip = false,
                ambientColor = if (selected) UIBlobBlue else UIShadowSoft,
                spotColor = if (selected) UIBlobBlue else UIShadowSoft
            )
            .clip(shape)
            .background(bgColor, shape)
            .border(1.dp, borderColor, shape)
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = item.icon,
            contentDescription = item.label,
            tint = contentColor,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = item.label,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CenterActionOrb(
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(54.dp)
            .shadow(
                elevation = 14.dp,
                shape = CircleShape,
                clip = false,
                ambientColor = UIBlobBlue,
                spotColor = UIBlobBlue
            )
            .clip(CircleShape)
            .background(UIActionBrush, CircleShape)
            .border(1.5.dp, Color.White.copy(alpha = if (UIIsDarkTheme) 0.28f else 0.55f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.Add,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(26.dp)
        )
    }
}

/**
 * 极简无框文字标签栏：选中项加粗 + 短胶囊底标，取代厚重的灰色分段框。
 */
@Composable
fun UIUnderlineTabs(
    tabs: List<UIUnderlineTabItem>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    horizontalSpacing: Dp = 20.dp,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(horizontalSpacing),
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEach { tab ->
            val selected = tab.key == selectedKey
            val labelText = if (tab.count != null) "${tab.label} ${tab.count}" else tab.label
            val interactionSource = remember { MutableInteractionSource() }

            Column(
                modifier = Modifier
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = { onSelect(tab.key) }
                    )
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = labelText,
                    fontSize = 14.5.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) UIFriendBarTitleColor else UIFriendBarItemMetaColor,
                    maxLines = 1
                )
                Spacer(Modifier.height(5.dp))
                Box(
                    modifier = Modifier
                        .width(18.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(50))
                        .then(
                            if (selected) {
                                Modifier.background(UIActionBrush)
                            } else {
                                Modifier.background(Color.Transparent)
                            }
                        )
                )
            }
        }
    }
}

/**
 * 悬浮圆形图标按钮：用于顶栏、沉浸式详情页返回/菜单、搜索入口等。
 */
@Composable
fun UICircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    tint: Color = UIFriendBarTitleColor,
    containerColor: Color = UIGlassSurfaceStrong,
    borderColor: Color = UIGlassStroke,
) {
    Box(
        modifier = modifier
            .size(size)
            .shadow(2.dp, CircleShape, clip = false, ambientColor = UIShadowSoft, spotColor = UIShadowSoft)
            .clip(CircleShape)
            .background(containerColor, CircleShape)
            .border(1.dp, borderColor, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(19.dp)
        )
    }
}

/**
 * 一级页面简洁顶栏：左侧我的头像 + 清晰页面大标题 + 右侧极简图标按钮。
 */
@Composable
fun UIHomeHeaderBar(
    title: String,
    userAvatarPath: String?,
    onAvatarClick: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        UIAvatar(
            name = "我",
            avatarPath = userAvatarPath,
            size = 38.dp,
            shape = CircleShape,
            modifier = Modifier
                .border(1.dp, UIGlassStroke, CircleShape)
                .clickable(onClick = onAvatarClick)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.3).sp,
            color = UIFriendBarTitleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = actions
        )
    }
}
