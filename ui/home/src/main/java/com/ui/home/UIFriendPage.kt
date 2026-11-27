@file:OptIn(ExperimentalFoundationApi::class)

package com.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ui.agent.UIFriendCrewList
import com.ui.agent.UIFriendSearchBar
import com.ui.agent.data.UIFriendListData
import com.ui.common.pageInsetsTop
import com.ui.common.theme.UIActionBrush
import com.ui.common.theme.UIActionSheet
import com.ui.common.theme.UIActionSheetItem
import com.ui.common.theme.UIAtelierBrass
import com.ui.common.theme.UIBlobBlue
import com.ui.common.theme.UICircleIconButton
import com.ui.common.theme.UIFloatingBottomBarHeight
import com.ui.common.theme.UIFriendBarItemSubtitleColor
import com.ui.common.theme.UIFriendBarRed
import com.ui.common.theme.UIFriendBarTagBgBlue
import com.ui.common.theme.UIFriendBarTagTextBlue
import com.ui.common.theme.UIFriendBarTitleColor2
import com.ui.common.theme.UIGlassStroke
import com.ui.common.theme.UIGlassSurfaceStrong
import com.ui.common.theme.UIGradientBackground
import com.ui.common.theme.UIHomeHeaderBar
import com.ui.common.theme.UIRadiusCard
import com.ui.common.theme.UIRadiusControl
import com.ui.common.theme.uiCard

/**
 * 独立的「智能体」一级页面：顶栏 + 搜索 + 探活过滤标签 + 好友名录。
 */
@Composable
fun UIFriendPage(
    list: List<UIFriendListData>,
    createdCount: Int = list.size,
    userAvatarPath: String? = null,
    searchText: String = "",
    onSearchTextChange: (String) -> Unit = {},
    onCreateClick: () -> Unit = {},
    onFriendClick: (UIFriendListData) -> Unit = {},
    onEditFriend: (String) -> Unit = {},
    onDeleteFriend: (String) -> Unit = {},
    onPickUserAvatar: () -> Unit = {},
    isProbing: Boolean = false,
    probeCompleted: Int = 0,
    probeTotal: Int = 0,
    probedCount: Int = 0,
    aliveCount: Int = 0,
    failedCount: Int = 0,
    onProbeAll: () -> Unit = {},
    onProbeFailed: () -> Unit = {},
    onProbeFriend: (String) -> Unit = {},
    onCancelProbe: () -> Unit = {},
) {
    var searchOpen by remember { mutableStateOf(false) }
    var pendingFriendAction by remember { mutableStateOf<UIFriendListData?>(null) }

    UIGradientBackground(modifier = Modifier.pageInsetsTop()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            UIHomeHeaderBar(
                title = "智能体",
                userAvatarPath = userAvatarPath,
                onAvatarClick = onPickUserAvatar,
                actions = {
                    if (createdCount > 0) {
                        if (isProbing) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(UIFriendBarTagBgBlue)
                                    .border(1.dp, UIFriendBarTagTextBlue.copy(alpha = 0.35f), CircleShape)
                                    .clickable(onClick = onCancelProbe),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = UIFriendBarTagTextBlue
                                )
                            }
                        } else {
                            UICircleIconButton(
                                icon = Icons.Filled.NetworkCheck,
                                contentDescription = "探活检测",
                                onClick = onProbeAll
                            )
                        }
                    }
                    UICircleIconButton(
                        icon = if (searchOpen || searchText.isNotBlank()) Icons.Filled.Close else Icons.Filled.Search,
                        contentDescription = "搜索智能体",
                        onClick = {
                            if (searchOpen || searchText.isNotBlank()) {
                                searchOpen = false
                                onSearchTextChange("")
                            } else {
                                searchOpen = true
                            }
                        }
                    )
                }
            )

            AnimatedVisibility(visible = searchOpen || searchText.isNotBlank()) {
                UIFriendSearchBar(
                    value = searchText,
                    onValueChange = onSearchTextChange,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            if (isProbing || failedCount > 0) {
                Spacer(Modifier.height(4.dp))
                CompactProbeBar(
                    isProbing = isProbing,
                    probeCompleted = probeCompleted,
                    probeTotal = probeTotal,
                    probedCount = probedCount,
                    createdCount = createdCount,
                    aliveCount = aliveCount,
                    failedCount = failedCount,
                    onCancelProbe = onCancelProbe,
                    onRetryFailed = onProbeFailed,
                )
            }

            Spacer(Modifier.height(4.dp))
            if (list.isEmpty()) {
                EmptyFriends(hasSearch = searchText.isNotBlank(), onCreateClick = onCreateClick)
            } else {
                UIFriendCrewList(
                    data = list,
                    onItemClick = onFriendClick,
                    onItemLongClick = { pendingFriendAction = it },
                    isProbing = isProbing,
                    onProbeFriend = { onProbeFriend(it.id) },
                    onProbeAll = onProbeAll,
                )
            }

            Spacer(Modifier.height(UIFloatingBottomBarHeight))
        }
    }

    pendingFriendAction?.let { friend ->
        UIActionSheet(
            title = friend.name,
            onDismiss = { pendingFriendAction = null },
            items = listOf(
                UIActionSheetItem(
                    label = "探活检测",
                    onClick = {
                        pendingFriendAction = null
                        onProbeFriend(friend.id)
                    }
                ),
                UIActionSheetItem(
                    label = "编辑资料",
                    onClick = {
                        pendingFriendAction = null
                        onEditFriend(friend.id)
                    }
                ),
                UIActionSheetItem(
                    label = "删除好友",
                    destructive = true,
                    onClick = {
                        pendingFriendAction = null
                        onDeleteFriend(friend.id)
                    }
                )
            )
        )
    }
}

@Composable
private fun CompactProbeBar(
    isProbing: Boolean,
    probeCompleted: Int,
    probeTotal: Int,
    probedCount: Int,
    createdCount: Int,
    aliveCount: Int,
    failedCount: Int,
    onCancelProbe: () -> Unit,
    onRetryFailed: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    val dotColor = if (isProbing) UIAtelierBrass else UIFriendBarRed
    val summary = when {
        isProbing && probeTotal > 0 -> "正在探活 $probeCompleted / $probeTotal"
        isProbing -> "正在探活…"
        else -> "已测 $probedCount/$createdCount · $aliveCount 可用 · $failedCount 异常"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(shape)
            .background(UIGlassSurfaceStrong)
            .border(1.dp, UIGlassStroke, shape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = summary,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontSize = 11.5.sp, color = UIFriendBarItemSubtitleColor)
        )
        Text(
            text = if (isProbing) "停止" else "重测异常",
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(UIFriendBarTagBgBlue)
                .clickable(onClick = if (isProbing) onCancelProbe else onRetryFailed)
                .padding(horizontal = 9.dp, vertical = 4.dp),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = UIFriendBarTagTextBlue
        )
    }
}

@Composable
private fun EmptyFriends(hasSearch: Boolean, onCreateClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 24.dp)
            .uiCard(shape = RoundedCornerShape(UIRadiusCard), elevation = 2.dp)
            .padding(horizontal = 24.dp, vertical = 34.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = if (hasSearch) "没有找到匹配的智能体" else "还没有 AI 好友",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = UIFriendBarTitleColor2
        )
        if (!hasSearch) {
            Spacer(Modifier.height(18.dp))
            Text(
                text = "+ 创建 AI 好友",
                modifier = Modifier
                    .shadow(6.dp, RoundedCornerShape(UIRadiusControl), clip = false, ambientColor = UIBlobBlue, spotColor = UIBlobBlue)
                    .clip(RoundedCornerShape(UIRadiusControl))
                    .background(UIActionBrush)
                    .clickable { onCreateClick() }
                    .padding(horizontal = 22.dp, vertical = 10.dp),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White
            )
        }
    }
}
