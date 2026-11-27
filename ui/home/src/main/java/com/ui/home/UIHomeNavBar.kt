package com.ui.home

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.NightlightRound
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.ui.common.theme.UIBottomNavItem
import com.ui.common.theme.UIFloatingBottomBar

/**
 * 首页四大分类页的底部悬浮导航条，将图标依赖收敛在 UI 层。
 */
@Composable
fun UIHomeFloatingNavBar(
    selectedKey: String,
    onSelect: (String) -> Unit,
    onCenterAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val navItems = remember {
        listOf(
            UIBottomNavItem(key = "AGENTS", label = "智能体", icon = Icons.Filled.ChatBubbleOutline),
            UIBottomNavItem(key = "ROOMS", label = "聊天室", icon = Icons.Filled.Forum),
            UIBottomNavItem(key = "WEREWOLF", label = "狼人杀", icon = Icons.Filled.NightlightRound),
            UIBottomNavItem(key = "SETTINGS", label = "设置", icon = Icons.Filled.Tune),
        )
    }
    UIFloatingBottomBar(
        items = navItems,
        selectedKey = selectedKey,
        onSelect = onSelect,
        onCenterAction = onCenterAction,
        modifier = modifier,
    )
}
