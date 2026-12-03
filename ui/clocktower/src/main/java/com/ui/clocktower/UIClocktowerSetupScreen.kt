package com.ui.clocktower

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ui.clocktower.data.UIClocktowerApiState
import com.ui.clocktower.data.UIClocktowerFriend
import com.ui.clocktower.data.UIClocktowerOption
import com.ui.common.UIAvatar
import com.ui.common.pageInsetsBottom
import com.ui.common.pageInsetsTop
import com.ui.common.theme.UIActionBrush
import com.ui.common.theme.UIFieldFill
import com.ui.common.theme.UIFriendBarCreateButtonText
import com.ui.common.theme.UIFriendBarItemMetaColor
import com.ui.common.theme.UIFriendBarItemSubtitleColor
import com.ui.common.theme.UIFriendBarOnlineGreen
import com.ui.common.theme.UIFriendBarRed
import com.ui.common.theme.UIFriendBarTagBgBlue
import com.ui.common.theme.UIFriendBarTagTextBlue
import com.ui.common.theme.UIFriendBarTitleColor
import com.ui.common.theme.UIGlassStroke
import com.ui.common.theme.UIGradientBackground
import com.ui.common.theme.UIRadiusCard
import com.ui.common.theme.UIRadiusControl
import com.ui.common.theme.UITopBar
import com.ui.common.theme.uiCard

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UIClocktowerSetupScreen(
    friends: List<UIClocktowerFriend>,
    turnLimits: List<UIClocktowerOption>,
    rolePreferences: List<UIClocktowerOption>,
    distributionSummaryForCount: (Int) -> String,
    probing: Boolean,
    starting: Boolean,
    error: String?,
    onBack: () -> Unit,
    onProbeAll: () -> Unit,
    onCancelStart: () -> Unit,
    onDismissError: () -> Unit,
    onStart: (
        selectedFriendIds: List<String>,
        humanPlays: Boolean,
        turnLimitKey: String,
        forcedRoleKey: String?,
        customPrompt: String,
    ) -> Unit,
) {
    var humanPlays by rememberSaveable { mutableStateOf(true) }
    var selectedIds by rememberSaveable {
        mutableStateOf(friends.take(6).map { it.id })
    }
    var limitKey by rememberSaveable { mutableStateOf("STANDARD") }
    var rolePrefKey by rememberSaveable { mutableStateOf("RANDOM") }
    var customPrompt by rememberSaveable { mutableStateOf("") }

    val totalCount = selectedIds.size + if (humanPlays) 1 else 0
    val countValid = totalCount in 5..12

    UIGradientBackground(modifier = Modifier.pageInsetsTop()) {
        Column(modifier = Modifier.fillMaxSize()) {
            UITopBar(
                title = "开局配置 · 暗流涌动",
                onBack = onBack,
                actions = {
                    Text(
                        text = if (probing) "检测中…" else "探活全部",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = UIFriendBarTagTextBlue,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = !probing && !starting, onClick = onProbeAll)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                },
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!error.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(UIFriendBarRed.copy(alpha = 0.12f))
                            .clickable(onClick = onDismissError)
                            .padding(12.dp),
                    ) {
                        Text(text = error, fontSize = 13.sp, color = UIFriendBarRed)
                    }
                }

                // 参与模式 & 人数配比预览
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .uiCard(shape = RoundedCornerShape(UIRadiusCard))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "亲自参战（占 1 号位）",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = UIFriendBarTitleColor,
                            )
                            Text(
                                text = if (humanPlays) "关闭则进入上帝观战模式（可见魔典、醉毒与全部私聊）" else "当前：上帝观战模式（纯 AI 互相私聊与提名）",
                                fontSize = 12.sp,
                                color = UIFriendBarItemSubtitleColor,
                            )
                        }
                        Switch(checked = humanPlays, onCheckedChange = { humanPlays = it })
                    }

                    Text(
                        text = if (countValid) {
                            "当前共 $totalCount 人 · ${distributionSummaryForCount(totalCount)}（含男爵可能 +2 外来者）"
                        } else {
                            "当前共 $totalCount 人 · 需凑足 5–12 人"
                        },
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (countValid) UIFriendBarTagTextBlue else UIFriendBarRed,
                    )
                }

                // 指定体验身份（仅参战模式）
                if (humanPlays && rolePreferences.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .uiCard(shape = RoundedCornerShape(UIRadiusCard))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "我的体验身份",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = UIFriendBarTitleColor,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            rolePreferences.forEach { opt ->
                                val selected = rolePrefKey == opt.key
                                Text(
                                    text = opt.label,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) UIFriendBarTagTextBlue else UIFriendBarItemSubtitleColor,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(if (selected) UIFriendBarTagBgBlue else UIFieldFill)
                                        .border(
                                            width = if (selected) 1.dp else 0.7.dp,
                                            color = if (selected) UIFriendBarTagTextBlue else UIGlassStroke,
                                            shape = RoundedCornerShape(50),
                                        )
                                        .clickable { rolePrefKey = opt.key }
                                        .padding(horizontal = 11.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }

                // 思考时限
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .uiCard(shape = RoundedCornerShape(UIRadiusCard))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "单步思考时限",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = UIFriendBarTitleColor,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        turnLimits.forEach { opt ->
                            val selected = limitKey == opt.key
                            Text(
                                text = opt.label,
                                fontSize = 12.5.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) UIFriendBarTagTextBlue else UIFriendBarItemSubtitleColor,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (selected) UIFriendBarTagBgBlue else UIFieldFill)
                                    .border(
                                        width = if (selected) 1.dp else 0.7.dp,
                                        color = if (selected) UIFriendBarTagTextBlue else UIGlassStroke,
                                        shape = RoundedCornerShape(50),
                                    )
                                    .clickable { limitKey = opt.key }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }

                // 选择参战 AI 好友
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .uiCard(shape = RoundedCornerShape(UIRadiusCard))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "挑选参战 AI 好友（已选 ${selectedIds.size} 位）",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = UIFriendBarTitleColor,
                        )
                        Text(
                            text = "全选/反选",
                            fontSize = 12.sp,
                            color = UIFriendBarTagTextBlue,
                            modifier = Modifier.clickable {
                                val maxAi = if (humanPlays) 11 else 12
                                selectedIds = if (selectedIds.size >= minOf(friends.size, maxAi)) {
                                    emptyList()
                                } else {
                                    friends.take(maxAi).map { it.id }
                                }
                            },
                        )
                    }

                    if (friends.isEmpty()) {
                        Text(
                            text = "当前暂无 AI 好友，请先在首页创建或批量生成好友",
                            fontSize = 13.sp,
                            color = UIFriendBarItemMetaColor,
                        )
                    } else {
                        friends.forEach { f ->
                            val picked = f.id in selectedIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (picked) UIFriendBarTagBgBlue.copy(alpha = 0.5f) else UIFieldFill)
                                    .clickable {
                                        selectedIds = if (picked) {
                                            selectedIds - f.id
                                        } else if (totalCount < 12) {
                                            selectedIds + f.id
                                        } else {
                                            selectedIds
                                        }
                                    }
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                UIAvatar(name = f.name, avatarPath = f.avatarPath, size = 36.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = f.name,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = UIFriendBarTitleColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = f.modelLabel,
                                        fontSize = 11.5.sp,
                                        color = UIFriendBarItemMetaColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                val dotColor = when (f.checkState) {
                                    UIClocktowerApiState.OK -> UIFriendBarOnlineGreen
                                    UIClocktowerApiState.FAILED -> UIFriendBarRed
                                    else -> UIFriendBarItemMetaColor
                                }
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(dotColor),
                                )
                                if (picked) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = UIFriendBarTagTextBlue,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // 自定义补充设定
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .uiCard(shape = RoundedCornerShape(UIRadiusCard))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "自定义补充规则/氛围提示（可选）",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = UIFriendBarTitleColor,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(UIRadiusControl))
                            .background(UIFieldFill)
                            .border(0.75.dp, UIGlassStroke, RoundedCornerShape(UIRadiusControl))
                            .padding(10.dp),
                    ) {
                        if (customPrompt.isEmpty()) {
                            Text(
                                text = "例如：鼓励第一天积极私聊对跳，发言更口语化一些",
                                fontSize = 13.sp,
                                color = UIFriendBarItemMetaColor,
                            )
                        }
                        BasicTextField(
                            value = customPrompt,
                            onValueChange = { customPrompt = it },
                            textStyle = TextStyle(fontSize = 13.sp, color = UIFriendBarTitleColor),
                            cursorBrush = SolidColor(UIFriendBarTagTextBlue),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .pageInsetsBottom()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(UIRadiusControl))
                        .background(if (countValid || starting) UIActionBrush else SolidColor(UIFriendBarItemMetaColor.copy(alpha = 0.35f)))
                        .clickable(enabled = countValid || starting) {
                            if (starting) {
                                onCancelStart()
                            } else {
                                onStart(
                                    selectedIds,
                                    humanPlays,
                                    limitKey,
                                    rolePrefKey.takeIf { it != "RANDOM" },
                                    customPrompt,
                                )
                            }
                        }
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (starting) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = UIFriendBarCreateButtonText,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "探活并初始化魔典中…（点击取消）",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = UIFriendBarCreateButtonText,
                            )
                        }
                    } else {
                        Text(
                            text = if (countValid) "进入《暗流涌动》" else "请至少凑齐 5 人（最多 12 人）",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = UIFriendBarCreateButtonText,
                        )
                    }
                }
            }
        }
    }
}
