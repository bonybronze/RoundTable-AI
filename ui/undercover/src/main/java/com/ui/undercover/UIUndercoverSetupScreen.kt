package com.ui.undercover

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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.ui.common.theme.UIFriendBarSubtitleColor
import com.ui.common.theme.UIFriendBarTabSelectedBg
import com.ui.common.theme.UIFriendBarTabSelectedText
import com.ui.common.theme.UIFriendBarTabUnselectedBg
import com.ui.common.theme.UIFriendBarTabUnselectedText
import com.ui.common.theme.UIFriendBarTagTextBlue
import com.ui.common.theme.UIFriendBarTitleColor
import com.ui.common.theme.UIGlassStroke
import com.ui.common.theme.UIGlassSurfaceStrong
import com.ui.common.theme.UIGradientBackground
import com.ui.common.theme.UIRadiusCard
import com.ui.common.theme.UIRadiusControl
import com.ui.common.theme.UITopBar
import com.ui.common.theme.uiCard
import com.ui.common.theme.uiControl
import com.ui.undercover.data.UIUndercoverApiState
import com.ui.undercover.data.UIUndercoverCategory
import com.ui.undercover.data.UIUndercoverChoiceOption
import com.ui.undercover.data.UIUndercoverFriend

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UIUndercoverSetupScreen(
    friends: List<UIUndercoverFriend>,
    categories: List<UIUndercoverCategory>,
    speechLengthOptions: List<UIUndercoverChoiceOption>,
    turnLimitOptions: List<UIUndercoverChoiceOption>,
    probing: Boolean,
    starting: Boolean = false,
    error: String?,
    onClearError: () -> Unit,
    onProbeAll: () -> Unit,
    onStart: (
        selectedFriendIds: List<String>,
        humanPlays: Boolean,
        categoryKey: String,
        useCustomWords: Boolean,
        customCivilianWord: String,
        customUndercoverWord: String,
        undercoverCount: Int,
        includeWhiteboard: Boolean,
        speechLengthKey: String,
        turnLimitKey: String,
        customPrompt: String,
    ) -> Unit,
    onBack: () -> Unit,
) {
    var selectedIds by rememberSaveable {
        mutableStateOf(friends.take(5).map { it.id })
    }
    var humanPlays by rememberSaveable { mutableStateOf(true) }
    var useCustomWords by rememberSaveable { mutableStateOf(false) }
    var categoryKey by rememberSaveable { mutableStateOf(categories.firstOrNull()?.key ?: "ALL") }
    var customCivilian by rememberSaveable { mutableStateOf("") }
    var customUndercover by rememberSaveable { mutableStateOf("") }
    var undercoverCount by rememberSaveable { mutableIntStateOf(1) }
    var includeWhiteboard by rememberSaveable { mutableStateOf(false) }
    var speechLengthKey by rememberSaveable { mutableStateOf(speechLengthOptions.getOrNull(1)?.key ?: "STANDARD") }
    var turnLimitKey by rememberSaveable { mutableStateOf(turnLimitOptions.getOrNull(1)?.key ?: "STANDARD") }
    var customPrompt by rememberSaveable { mutableStateOf("") }

    val totalPlayers = selectedIds.size + if (humanPlays) 1 else 0
    val maxUndercover = ((totalPlayers - 1) / 3).coerceIn(1, 3)
    val effectiveUndercover = undercoverCount.coerceIn(1, maxUndercover)
    val effectiveWhiteboard = if (totalPlayers >= 5 && includeWhiteboard) 1 else 0
    val civilianCount = (totalPlayers - effectiveUndercover - effectiveWhiteboard).coerceAtLeast(0)

    val validationMessage = remember(
        totalPlayers,
        civilianCount,
        effectiveUndercover,
        useCustomWords,
        customCivilian,
        customUndercover,
    ) {
        when {
            totalPlayers < 4 -> "请至少凑齐 4 名玩家（当前 $totalPlayers 人）"
            totalPlayers > 12 -> "最多支持 12 名玩家（当前 $totalPlayers 人）"
            civilianCount < 2 || effectiveUndercover >= civilianCount -> "平民人数需要多于卧底"
            useCustomWords && customCivilian.isBlank() -> "请填写平民底牌词"
            useCustomWords && customUndercover.isBlank() -> "请填写卧底底牌词"
            useCustomWords && customCivilian.trim().equals(customUndercover.trim(), ignoreCase = true) -> "平民词与卧底词不能相同"
            else -> null
        }
    }

    UIGradientBackground(modifier = Modifier.pageInsetsTop()) {
        Column(modifier = Modifier.fillMaxSize()) {
            UITopBar(title = "新开谁是卧底", onBack = onBack)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (error != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(UIRadiusControl))
                            .background(UIFriendBarRed.copy(alpha = 0.12f))
                            .border(1.dp, UIFriendBarRed.copy(alpha = 0.3f), RoundedCornerShape(UIRadiusControl))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = error, modifier = Modifier.weight(1f), fontSize = 13.sp, color = UIFriendBarRed)
                        Text(
                            text = "关闭",
                            modifier = Modifier
                                .clickable(onClick = onClearError)
                                .padding(horizontal = 8.dp),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = UIFriendBarRed,
                        )
                    }
                }

                // 参与模式 + 身份人数配比
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .uiCard(shape = RoundedCornerShape(UIRadiusCard))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "对局配置（共 $totalPlayers 人）",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = UIFriendBarTitleColor,
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(true to "亲身参战", false to "纯 AI 观战").forEach { (plays, label) ->
                            val selected = humanPlays == plays
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(UIRadiusControl))
                                    .background(if (selected) UIFriendBarTabSelectedBg else UIFriendBarTabUnselectedBg)
                                    .clickable { humanPlays = plays }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) UIFriendBarTabSelectedText else UIFriendBarTabUnselectedText,
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("卧底人数", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = UIFriendBarTitleColor)
                            Text(
                                text = "平民 $civilianCount · 卧底 $effectiveUndercover" + if (effectiveWhiteboard > 0) " · 白板 1" else "",
                                fontSize = 12.sp,
                                color = UIFriendBarSubtitleColor,
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StepperIconButton(
                                enabled = effectiveUndercover > 1,
                                onClick = { undercoverCount = (effectiveUndercover - 1).coerceAtLeast(1) }
                            ) {
                                Icon(Icons.Filled.Remove, contentDescription = "减少", modifier = Modifier.size(16.dp), tint = UIFriendBarTitleColor)
                            }
                            Text(
                                text = "$effectiveUndercover",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = UIFriendBarTitleColor,
                            )
                            StepperIconButton(
                                enabled = effectiveUndercover < maxUndercover,
                                onClick = { undercoverCount = (effectiveUndercover + 1).coerceAtMost(maxUndercover) }
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = "增加", modifier = Modifier.size(16.dp), tint = UIFriendBarTitleColor)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("加入白板角色（无词盲猜）", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = UIFriendBarTitleColor)
                            Text(
                                text = if (totalPlayers >= 5) "出局可猜一次平民词，猜中即反杀获胜" else "需满 5 名玩家后开启",
                                fontSize = 12.sp,
                                color = UIFriendBarSubtitleColor,
                            )
                        }
                        Switch(
                            checked = includeWhiteboard && totalPlayers >= 5,
                            onCheckedChange = { if (totalPlayers >= 5) includeWhiteboard = it },
                            enabled = totalPlayers >= 5,
                            colors = SwitchDefaults.colors(checkedTrackColor = UIFriendBarTagTextBlue)
                        )
                    }
                }

                // 词库选择 / 自定义词组
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .uiCard(shape = RoundedCornerShape(UIRadiusCard))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "词组来源",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = UIFriendBarTitleColor,
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(false to "随机词库抽词", true to "自定义词组").forEach { (custom, label) ->
                            val selected = useCustomWords == custom
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(UIRadiusControl))
                                    .background(if (selected) UIFriendBarTabSelectedBg else UIFriendBarTabUnselectedBg)
                                    .clickable { useCustomWords = custom }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) UIFriendBarTabSelectedText else UIFriendBarTabUnselectedText,
                                )
                            }
                        }
                    }

                    if (!useCustomWords) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            categories.forEach { cat ->
                                val selected = categoryKey == cat.key
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(if (selected) UIFriendBarTabSelectedBg else UIFriendBarTabUnselectedBg)
                                        .clickable { categoryKey = cat.key }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = "${cat.label} (${cat.count})",
                                        fontSize = 12.5.sp,
                                        color = if (selected) UIFriendBarTabSelectedText else UIFriendBarTabUnselectedText,
                                    )
                                }
                            }
                        }
                        if (humanPlays) {
                            Text(
                                text = "参战模式下开局随机抽词并保密，发牌后可点击自己的身份牌偷看底牌。",
                                fontSize = 12.sp,
                                color = UIFriendBarItemMetaColor,
                            )
                        }
                    } else {
                        SetupInputField(
                            value = customCivilian,
                            onValueChange = { customCivilian = it },
                            placeholder = "输入平民词（例如：珍珠奶茶）",
                        )
                        SetupInputField(
                            value = customUndercover,
                            onValueChange = { customUndercover = it },
                            placeholder = "输入卧底词（例如：拿铁咖啡）",
                        )
                    }
                }

                // 节奏设定
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .uiCard(shape = RoundedCornerShape(UIRadiusCard))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "发言与节奏",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = UIFriendBarTitleColor,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        speechLengthOptions.forEach { opt ->
                            val selected = speechLengthKey == opt.key
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) UIFriendBarTabSelectedBg else UIFriendBarTabUnselectedBg)
                                    .clickable { speechLengthKey = opt.key }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "${opt.label} · ${opt.hint}",
                                    fontSize = 12.sp,
                                    color = if (selected) UIFriendBarTabSelectedText else UIFriendBarTabUnselectedText,
                                )
                            }
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        turnLimitOptions.forEach { opt ->
                            val selected = turnLimitKey == opt.key
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) UIFriendBarTabSelectedBg else UIFriendBarTabUnselectedBg)
                                    .clickable { turnLimitKey = opt.key }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "${opt.label}（${opt.hint}）",
                                    fontSize = 12.sp,
                                    color = if (selected) UIFriendBarTabSelectedText else UIFriendBarTabUnselectedText,
                                )
                            }
                        }
                    }
                    SetupInputField(
                        value = customPrompt,
                        onValueChange = { customPrompt = it },
                        placeholder = "可选：本局补充规则或氛围提示（如“禁止形容颜色”“全员文艺腔”）",
                    )
                }

                // AI 牌友名单
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .uiCard(shape = RoundedCornerShape(UIRadiusCard))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "邀请 AI 好友（已选 ${selectedIds.size} 位）",
                            modifier = Modifier.weight(1f),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = UIFriendBarTitleColor,
                        )
                        val busy = probing || starting
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(UIGlassSurfaceStrong)
                                .border(1.dp, UIGlassStroke, RoundedCornerShape(50))
                                .clickable(enabled = !busy, onClick = onProbeAll)
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            if (busy) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            } else {
                                Text("检测连通性", fontSize = 12.sp, color = UIFriendBarTagTextBlue)
                            }
                        }
                    }

                    if (friends.isEmpty()) {
                        Text(
                            text = "暂无 AI 好友，请先在「智能体」页创建几位好友。",
                            fontSize = 13.sp,
                            color = UIFriendBarSubtitleColor,
                        )
                    } else {
                        friends.forEach { friend ->
                            val checked = friend.id in selectedIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(UIRadiusControl))
                                    .background(if (checked) UIFriendBarTagTextBlue.copy(alpha = 0.08f) else UIFieldFill)
                                    .border(
                                        1.dp,
                                        if (checked) UIFriendBarTagTextBlue.copy(alpha = 0.45f) else UIGlassStroke,
                                        RoundedCornerShape(UIRadiusControl)
                                    )
                                    .clickable {
                                        selectedIds = if (checked) {
                                            selectedIds - friend.id
                                        } else if (selectedIds.size < (if (humanPlays) 11 else 12)) {
                                            selectedIds + friend.id
                                        } else {
                                            selectedIds
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                UIAvatar(name = friend.name, avatarPath = friend.avatarPath, size = 36.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = friend.name,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = UIFriendBarTitleColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        val dotColor = when (friend.checkState) {
                                            UIUndercoverApiState.OK -> UIFriendBarOnlineGreen
                                            UIUndercoverApiState.FAILED -> UIFriendBarRed
                                            UIUndercoverApiState.CHECKING -> UIFriendBarTagTextBlue
                                            UIUndercoverApiState.UNCHECKED -> UIFriendBarItemMetaColor.copy(alpha = 0.45f)
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(dotColor)
                                        )
                                    }
                                    Text(
                                        text = friend.checkMessage?.takeIf { friend.checkState == UIUndercoverApiState.FAILED }
                                            ?: "${friend.role.ifBlank { "好友" }} · ${friend.modelLabel}",
                                        fontSize = 11.5.sp,
                                        color = if (friend.checkState == UIUndercoverApiState.FAILED) UIFriendBarRed else UIFriendBarItemSubtitleColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(if (checked) UIFriendBarCreateButtonText else Color.Transparent)
                                        .border(
                                            1.5.dp,
                                            if (checked) UIFriendBarCreateButtonText else UIFriendBarItemMetaColor,
                                            CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (checked) {
                                        Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 底部开局按钮
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(UIGlassSurfaceStrong)
                    .pageInsetsBottom()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                if (validationMessage != null) {
                    Text(
                        text = validationMessage,
                        fontSize = 12.sp,
                        color = UIFriendBarRed,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }
                val busy = probing || starting
                val canStart = validationMessage == null && !busy
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .then(
                            if (canStart) Modifier.background(UIActionBrush)
                            else Modifier.background(UIFriendBarTabUnselectedBg)
                        )
                        .clickable(enabled = canStart) {
                            onStart(
                                selectedIds,
                                humanPlays,
                                categoryKey,
                                useCustomWords,
                                customCivilian.trim(),
                                customUndercover.trim(),
                                effectiveUndercover,
                                effectiveWhiteboard > 0,
                                speechLengthKey,
                                turnLimitKey,
                                customPrompt.trim(),
                            )
                        }
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (busy) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = UIFriendBarItemMetaColor,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (starting) "正在检测连通性并开局…" else "正在检测连通性…",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = UIFriendBarItemMetaColor,
                            )
                        }
                    } else {
                        Text(
                            text = "发牌开局（$totalPlayers 人局）",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (canStart) Color.White else UIFriendBarItemMetaColor,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StepperIconButton(
    enabled: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .uiControl(shape = RoundedCornerShape(9.dp), color = if (enabled) UIGlassSurfaceStrong else UIFieldFill)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = { content() }
    )
}

@Composable
private fun SetupInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(UIRadiusControl))
            .background(UIFieldFill)
            .border(1.dp, UIGlassStroke, RoundedCornerShape(UIRadiusControl))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        if (value.isEmpty()) {
            Text(text = placeholder, fontSize = 13.sp, color = UIFriendBarItemMetaColor)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = TextStyle(fontSize = 13.5.sp, color = UIFriendBarTitleColor),
            cursorBrush = SolidColor(UIFriendBarTagTextBlue),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
