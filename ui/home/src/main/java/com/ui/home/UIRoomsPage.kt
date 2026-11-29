@file:OptIn(ExperimentalFoundationApi::class)

package com.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ui.agent.UIFriendSearchBar
import com.ui.common.UIAvatar
import com.ui.common.UIGroupAvatar
import com.ui.common.pageInsetsTop
import com.ui.common.theme.UIActionBrush
import com.ui.common.theme.UIActionSheet
import com.ui.common.theme.UIActionSheetItem
import com.ui.common.theme.UIAtelierBrass
import com.ui.common.theme.UIAtelierBrassBg
import com.ui.common.theme.UIBlobBlue
import com.ui.common.theme.UICircleIconButton
import com.ui.common.theme.UIDialogButtons
import com.ui.common.theme.UIFloatingBottomBarHeight
import com.ui.common.theme.UIFriendBarItemMetaColor
import com.ui.common.theme.UIFriendBarRed
import com.ui.common.theme.UIFriendBarTitleColor2
import com.ui.common.theme.UIGlassStroke
import com.ui.common.theme.UIGlassSurfaceStrong
import com.ui.common.theme.UIGradientBackground
import com.ui.common.theme.UIHomeHeaderBar
import com.ui.common.theme.UIIosDialog
import com.ui.common.theme.UIRadiusCard
import com.ui.common.theme.UIRadiusControl
import com.ui.common.theme.uiCard
import com.ui.room.data.UIRoomData

/**
 * 独立的「聊天室」一级页面：垂直列表展示所有群聊，不再缩在首页横滑栏里。
 */
@Composable
fun UIRoomsPage(
    rooms: List<UIRoomData>,
    userAvatarPath: String?,
    searchText: String,
    onSearchTextChange: (String) -> Unit,
    onCreateRoom: () -> Unit,
    onRoomClick: (UIRoomData) -> Unit,
    onDeleteRoom: (String) -> Unit,
    onTogglePin: (String) -> Unit,
    onPickUserAvatar: () -> Unit,
) {
    var searchOpen by remember { mutableStateOf(false) }
    var pendingRoomAction by remember { mutableStateOf<UIRoomData?>(null) }
    var pendingRoomDelete by remember { mutableStateOf<UIRoomData?>(null) }

    UIGradientBackground(modifier = Modifier.pageInsetsTop()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            UIHomeHeaderBar(
                title = "聊天室",
                userAvatarPath = userAvatarPath,
                onAvatarClick = onPickUserAvatar,
                actions = {
                    UICircleIconButton(
                        icon = if (searchOpen || searchText.isNotBlank()) Icons.Filled.Close else Icons.Filled.Search,
                        contentDescription = "搜索聊天室",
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

            Spacer(Modifier.height(6.dp))

            if (rooms.isEmpty()) {
                EmptyRooms(
                    hasSearch = searchText.isNotBlank(),
                    onCreateRoom = onCreateRoom
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rooms.forEach { room ->
                        RoomListCard(
                            room = room,
                            onClick = { onRoomClick(room) },
                            onLongClick = { pendingRoomAction = room }
                        )
                    }
                }
            }

            Spacer(Modifier.height(UIFloatingBottomBarHeight))
        }
    }

    pendingRoomAction?.let { room ->
        UIActionSheet(
            title = room.name,
            onDismiss = { pendingRoomAction = null },
            items = listOf(
                UIActionSheetItem(
                    label = if (room.pinned) "取消置顶" else "置顶聊天室",
                    onClick = {
                        pendingRoomAction = null
                        onTogglePin(room.id)
                    }
                ),
                UIActionSheetItem(
                    label = "删除聊天室",
                    destructive = true,
                    onClick = {
                        pendingRoomAction = null
                        pendingRoomDelete = room
                    }
                )
            )
        )
    }

    pendingRoomDelete?.let { room ->
        UIIosDialog(
            title = "删除聊天室",
            subtitle = "将删除「${room.name}」及全部消息，无法恢复。",
            onDismiss = { pendingRoomDelete = null },
            actions = {
                UIDialogButtons(
                    confirmText = "删除",
                    confirmColor = UIFriendBarRed,
                    onConfirm = {
                        pendingRoomDelete = null
                        onDeleteRoom(room.id)
                    },
                    onCancel = { pendingRoomDelete = null }
                )
            }
        )
    }
}

@Composable
private fun RoomListCard(
    room: UIRoomData,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .uiCard(
                shape = RoundedCornerShape(UIRadiusCard),
                color = UIGlassSurfaceStrong,
                borderColor = if (room.pinned) UIAtelierBrass.copy(alpha = 0.45f) else UIGlassStroke,
                elevation = 2.dp
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (room.avatarPath != null) {
            UIAvatar(
                name = room.name,
                avatarPath = room.avatarPath,
                size = 46.dp,
                shape = RoundedCornerShape(14.dp)
            )
        } else {
            UIGroupAvatar(
                members = room.memberAvatars,
                size = 46.dp,
                shape = RoundedCornerShape(14.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = room.name,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = UIFriendBarTitleColor2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (room.pinned) {
                    Text(
                        text = "置顶",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = UIAtelierBrass,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(UIAtelierBrassBg)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = "${room.memberCount} 位成员",
                fontSize = 12.sp,
                color = UIFriendBarItemMetaColor
            )
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = UIFriendBarItemMetaColor,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun EmptyRooms(hasSearch: Boolean, onCreateRoom: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 24.dp)
            .uiCard(shape = RoundedCornerShape(UIRadiusCard), elevation = 2.dp)
            .padding(horizontal = 24.dp, vertical = 34.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Filled.Group,
            contentDescription = null,
            tint = UIFriendBarItemMetaColor,
            modifier = Modifier.size(34.dp)
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = if (hasSearch) "没有匹配的聊天室" else "还没有聊天室",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = UIFriendBarTitleColor2
        )
        if (!hasSearch) {
            Spacer(Modifier.height(18.dp))
            Text(
                text = "+ 新建聊天室",
                modifier = Modifier
                    .shadow(6.dp, RoundedCornerShape(UIRadiusControl), clip = false, ambientColor = UIBlobBlue, spotColor = UIBlobBlue)
                    .clip(RoundedCornerShape(UIRadiusControl))
                    .background(UIActionBrush)
                    .clickable(onClick = onCreateRoom)
                    .padding(horizontal = 22.dp, vertical = 10.dp),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White
            )
        }
    }
}
