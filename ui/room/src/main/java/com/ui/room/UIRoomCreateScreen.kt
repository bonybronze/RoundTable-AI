package com.ui.room

import com.ui.common.pageInsetsBottom
import com.ui.common.pageInsetsTop
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ui.room.data.UIRoomMember
import com.ui.common.UIAvatar
import com.ui.common.theme.UIBlobBlue
import com.ui.common.theme.UIActionBrush
import com.ui.common.theme.UIGlassStroke
import com.ui.common.theme.UIGlassSurface
import com.ui.common.theme.UIGlassSurfaceStrong
import com.ui.common.theme.UIGradientBackground
import com.ui.common.theme.UIRadiusCard
import com.ui.common.theme.UIRadiusControl
import com.ui.common.theme.UIShadowSoft
import com.ui.common.theme.UITopBar
import com.ui.common.theme.uiCard
import com.ui.common.theme.uiControl
import com.ui.common.theme.UIFriendBarCreateButtonBg
import com.ui.common.theme.UIFriendBarCreateButtonText
import com.ui.common.theme.UIFriendBarItemSubtitleColor
import com.ui.common.theme.UIFriendBarSubtitleColor
import com.ui.common.theme.UIFriendBarTagTextBlue
import com.ui.common.theme.UIFriendBarTitleColor
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.shadow

@Composable
fun UIRoomCreateScreen(
    name: String,
    prompt: String,
    friends: List<UIRoomMember>,
    selectedIds: Set<String>,
    maxMembers: Int,
    onNameChange: (String) -> Unit,
    onPromptChange: (String) -> Unit,
    onToggleFriend: (String) -> Unit,
    onCancel: () -> Unit,
    onCreate: () -> Unit
) {
    val canCreate = selectedIds.size in 2..maxMembers
    var step by rememberSaveable { mutableIntStateOf(0) }
    var search by rememberSaveable { mutableStateOf("") }
    val visibleFriends = if (search.isBlank()) {
        friends
    } else {
        friends.filter { friend ->
            friend.name.contains(search, ignoreCase = true) ||
                friend.role.contains(search, ignoreCase = true) ||
                friend.model.contains(search, ignoreCase = true)
        }
    }

    val handleBack = {
        if (step == 1) step = 0 else onCancel()
    }
    BackHandler(enabled = step == 1) { step = 0 }

    UIGradientBackground(modifier = Modifier.pageInsetsTop()) {
        Column(modifier = Modifier.fillMaxSize()) {
            UITopBar(
                title = if (step == 0) "选择成员（${selectedIds.size}/$maxMembers）" else "新建聊天室",
                onBack = handleBack
            )

            if (step == 0) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LabeledField(
                        label = "搜索好友",
                        value = search,
                        onValueChange = { search = it },
                        placeholder = "昵称 / 角色 / 模型",
                        singleLine = true
                    )

                    if (friends.isEmpty()) {
                        Text(
                            text = "还没有 AI 好友",
                            fontSize = 13.sp,
                            color = UIFriendBarSubtitleColor,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    } else if (visibleFriends.isEmpty()) {
                        Text(
                            text = "没有匹配的好友",
                            fontSize = 13.sp,
                            color = UIFriendBarSubtitleColor,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .uiCard(shape = RoundedCornerShape(UIRadiusCard))
                                .padding(vertical = 4.dp)
                        ) {
                            items(visibleFriends, key = { it.id }) { friend ->
                                val checked = friend.id in selectedIds
                                val canToggle = checked || selectedIds.size < maxMembers
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = canToggle) { onToggleFriend(friend.id) }
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    UIAvatar(
                                        name = friend.name,
                                        avatarPath = friend.avatarPath,
                                        size = 40.dp,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = friend.name,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = UIFriendBarTitleColor
                                        )
                                        val meta = listOf(friend.role, friend.model)
                                            .filter { it.isNotBlank() }
                                            .joinToString(" · ")
                                        if (meta.isNotBlank()) {
                                            Text(
                                                text = meta,
                                                fontSize = 12.sp,
                                                color = UIFriendBarItemSubtitleColor
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .then(
                                                if (checked) {
                                                    Modifier.background(UIActionBrush)
                                                } else {
                                                    Modifier.border(
                                                        1.5.dp,
                                                        UIGlassStroke,
                                                        CircleShape
                                                    )
                                                }
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (checked) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                val selectedMembers = friends.filter { it.id in selectedIds }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .uiCard(shape = RoundedCornerShape(UIRadiusCard))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        items(selectedMembers, key = { it.id }) { member ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                UIAvatar(
                                    name = member.name,
                                    avatarPath = member.avatarPath,
                                    size = 38.dp,
                                    shape = CircleShape
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = member.name,
                                    fontSize = 11.sp,
                                    color = UIFriendBarItemSubtitleColor,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    LabeledField(
                        label = "聊天室名称（可选）",
                        value = name,
                        onValueChange = onNameChange,
                        placeholder = "例如：产品评审团",
                        singleLine = true
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "模板",
                            fontSize = 12.sp,
                            color = UIFriendBarItemSubtitleColor
                        )
                        roomTemplates.forEach { template ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(UIGlassSurfaceStrong)
                                    .border(
                                        0.5.dp,
                                        UIFriendBarCreateButtonText.copy(alpha = 0.18f),
                                        RoundedCornerShape(50)
                                    )
                                    .clickable {
                                        onPromptChange(template.prompt)
                                        if (name.isBlank()) onNameChange(template.title)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = template.title,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = UIFriendBarCreateButtonText
                                )
                            }
                        }
                    }

                    LabeledField(
                        label = "房间设定（可选）",
                        value = prompt,
                        onValueChange = onPromptChange,
                        placeholder = "例如：你们是评审团，各自给结论，不要互相重复",
                        minLines = 3,
                        maxLines = 6
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .uiCard(shape = RoundedCornerShape(UIRadiusCard), elevation = 12.dp)
                    .pageInsetsBottom()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                val ctaEnabled = canCreate
                val ctaLabel = when {
                    step == 0 && !canCreate -> "至少选择 2 位好友"
                    step == 0 -> "下一步（已选 ${selectedIds.size}）"
                    else -> "创建并进入"
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .shadow(
                            elevation = if (ctaEnabled) 10.dp else 0.dp,
                            shape = RoundedCornerShape(UIRadiusControl),
                            clip = false,
                            ambientColor = UIBlobBlue,
                            spotColor = UIBlobBlue
                        )
                        .clip(RoundedCornerShape(UIRadiusControl))
                        .then(
                            if (ctaEnabled) {
                                Modifier.background(UIActionBrush)
                            } else {
                                Modifier.background(UIGlassSurface)
                            }
                        )
                        .clickable(enabled = ctaEnabled) {
                            if (step == 0) step = 1 else onCreate()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = ctaLabel,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (ctaEnabled) Color.White else UIFriendBarItemSubtitleColor
                    )
                }
            }
        }
    }
}

/** iOS 风格的胶囊输入框，避免 Material 描边输入框的视觉割裂。 */
@Composable
private fun LabeledField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 6
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = UIFriendBarItemSubtitleColor
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .uiControl(
                    shape = RoundedCornerShape(UIRadiusControl),
                    color = UIGlassSurfaceStrong
                )
                .padding(horizontal = 14.dp, vertical = if (singleLine) 12.dp else 10.dp)
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    fontSize = 14.sp,
                    color = UIFriendBarItemSubtitleColor.copy(alpha = 0.7f)
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.fillMaxWidth(),
                textStyle = TextStyle(fontSize = 14.sp, color = UIFriendBarTitleColor),
                singleLine = singleLine,
                minLines = minLines,
                maxLines = maxLines,
                cursorBrush = SolidColor(UIFriendBarCreateButtonText),
                keyboardOptions = KeyboardOptions(
                    imeAction = if (singleLine) ImeAction.Done else ImeAction.Default
                )
            )
        }
    }
}

private data class RoomTemplate(val title: String, val prompt: String)

private val roomTemplates = listOf(
    RoomTemplate(
        title = "评审团",
        prompt = "你们是一个评审团。针对用户的问题，每人先给出独立结论，再给 2 条理由；不要重复其他人的观点。"
    ),
    RoomTemplate(
        title = "头脑风暴",
        prompt = "你们在开头脑风暴会。每个人提出 2–3 个不同的想法，鼓励发散，不要只附和别人。"
    ),
    RoomTemplate(
        title = "角色扮演",
        prompt = "你们在演一场即兴情景剧。保持各自人设，用对话推进剧情，每次回复不超过 100 字。"
    )
)
