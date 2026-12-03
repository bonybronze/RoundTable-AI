package com.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.NightlightRound
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ui.common.pageInsetsTop
import com.ui.common.theme.UIActionBrush
import com.ui.common.theme.UIFloatingBottomBarHeight
import com.ui.common.theme.UIFriendBarCreateButtonText
import com.ui.common.theme.UIFriendBarItemMetaColor
import com.ui.common.theme.UIFriendBarItemSubtitleColor
import com.ui.common.theme.UIFriendBarOnlineGreen
import com.ui.common.theme.UIFriendBarSubtitleColor
import com.ui.common.theme.UIFriendBarTagBgBlue
import com.ui.common.theme.UIFriendBarTitleColor
import com.ui.common.theme.UIGlassStroke
import com.ui.common.theme.UIGlassSurfaceStrong
import com.ui.common.theme.UIGradientBackground
import com.ui.common.theme.UIHeroBrush
import com.ui.common.theme.UIHomeHeaderBar
import com.ui.common.theme.UIRadiusCard
import com.ui.common.theme.UIWerewolfHeroBrush
import com.ui.common.theme.uiCard

@Composable
fun UIGamesHubPage(
    userAvatarPath: String?,
    onPickUserAvatar: () -> Unit,
    werewolfActiveCount: Int,
    werewolfTotalCount: Int,
    undercoverActiveCount: Int,
    undercoverTotalCount: Int,
    clocktowerActiveCount: Int = 0,
    clocktowerTotalCount: Int = 0,
    onOpenWerewolf: () -> Unit,
    onNewWerewolf: () -> Unit,
    onOpenUndercover: () -> Unit,
    onNewUndercover: () -> Unit,
    onOpenClocktower: () -> Unit = {},
    onNewClocktower: () -> Unit = {},
) {
    UIGradientBackground(modifier = Modifier.pageInsetsTop()) {
        Column(modifier = Modifier.fillMaxSize()) {
            UIHomeHeaderBar(
                title = "桌游",
                userAvatarPath = userAvatarPath,
                onAvatarClick = onPickUserAvatar,
            )

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 6.dp,
                    bottom = UIFloatingBottomBarHeight
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(key = "hub-subtitle") {
                    Text(
                        text = "选择桌游玩法，与 AI 好友同桌博弈",
                        fontSize = 13.sp,
                        color = UIFriendBarItemSubtitleColor,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                item(key = "card-werewolf") {
                    GameHubCard(
                        title = "狼人杀",
                        subtitle = "6–12 人策略推理 · 警上悍跳、夜晚博弈与 GM 实时台账",
                        icon = Icons.Filled.NightlightRound,
                        iconBrush = UIWerewolfHeroBrush,
                        activeCount = werewolfActiveCount,
                        totalCount = werewolfTotalCount,
                        defaultBadge = "经典推理",
                        tags = listOf("支持参战/观战", "自定义板子", "AI 语音朗读"),
                        onOpen = onOpenWerewolf,
                        onNewGame = onNewWerewolf,
                    )
                }

                item(key = "card-undercover") {
                    GameHubCard(
                        title = "谁是卧底",
                        subtitle = "4–12 人词语推理 · 随机起始发言、盲词伪装与白板爆词反杀",
                        icon = Icons.Filled.Psychology,
                        iconBrush = UIHeroBrush,
                        activeCount = undercoverActiveCount,
                        totalCount = undercoverTotalCount,
                        defaultBadge = "经典词游",
                        tags = listOf("80+ 内置词库", "自定义词组", "白板爆词反杀"),
                        onOpen = onOpenUndercover,
                        onNewGame = onNewUndercover,
                    )
                }

                item(key = "card-clocktower") {
                    GameHubCard(
                        title = "血染钟楼 · 暗流涌动",
                        subtitle = "5–12 人魔典推理 · 自由私聊、醉酒/中毒假讯、顺时针与幽灵投票",
                        icon = Icons.Filled.MenuBook,
                        iconBrush = UIWerewolfHeroBrush,
                        activeCount = clocktowerActiveCount,
                        totalCount = clocktowerTotalCount,
                        defaultBadge = "试验新玩法",
                        tags = listOf("22 角色魔典", "白天自由私聊", "死后幽灵一票"),
                        onOpen = onOpenClocktower,
                        onNewGame = onNewClocktower,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameHubCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconBrush: Brush,
    activeCount: Int,
    totalCount: Int,
    defaultBadge: String,
    tags: List<String>,
    onOpen: () -> Unit,
    onNewGame: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .uiCard(shape = RoundedCornerShape(UIRadiusCard))
            .clickable(onClick = onOpen)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(iconBrush),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = UIFriendBarTitleColor,
                    )
                    Spacer(Modifier.width(8.dp))
                    val badgeText = when {
                        activeCount > 0 -> "进行中 $activeCount 局"
                        totalCount > 0 -> "历史 $totalCount 局"
                        else -> defaultBadge
                    }
                    val badgeBg = if (activeCount > 0) UIFriendBarOnlineGreen.copy(alpha = 0.14f) else UIFriendBarTagBgBlue
                    val badgeColor = if (activeCount > 0) UIFriendBarOnlineGreen else UIFriendBarCreateButtonText
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(badgeBg)
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = badgeText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = badgeColor,
                        )
                    }
                }
                Text(
                    text = subtitle,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = UIFriendBarSubtitleColor,
                )
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            tags.forEach { tag ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(UIGlassSurfaceStrong)
                        .border(0.75.dp, UIGlassStroke, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = tag,
                        fontSize = 11.sp,
                        color = UIFriendBarItemMetaColor,
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(UIGlassSurfaceStrong)
                    .border(1.dp, UIGlassStroke, RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpen)
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "历史战绩",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = UIFriendBarTitleColor,
                )
                Spacer(Modifier.width(2.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = UIFriendBarItemMetaColor,
                    modifier = Modifier.size(16.dp)
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(UIActionBrush)
                    .clickable(onClick = onNewGame)
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "新开一局",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
            }
        }
    }
}
