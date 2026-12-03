package com.ui.agent

import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.ui.agent.data.UIBalanceState
import com.ui.agent.data.UIBalanceStatus
import com.ui.agent.data.UIBalanceTone
import com.ui.common.UIAvatar
import com.ui.common.UIAvatarCropDialog
import com.ui.common.data.getRandomColor
import com.ui.common.pageInsetsBottom
import com.ui.common.pageInsetsTop
import com.ui.common.rememberAvatarBitmap
import com.ui.common.theme.UIActionBrush
import com.ui.common.theme.UIAtelierBrass
import com.ui.common.theme.UIAtelierJade
import com.ui.common.theme.UIAtelierJadeBg
import com.ui.common.theme.UIBlobBlue
import com.ui.common.theme.UICircleIconButton
import com.ui.common.theme.UIFieldFill
import com.ui.common.theme.UIFriendBarCreateButtonText
import com.ui.common.theme.UIFriendBarItemMetaColor
import com.ui.common.theme.UIFriendBarItemSubtitleColor
import com.ui.common.theme.UIFriendBarItemTitleColor
import com.ui.common.theme.UIFriendBarRed
import com.ui.common.theme.UIFriendBarTitleColor
import com.ui.common.theme.UIGlassStroke
import com.ui.common.theme.UIGlassSurfaceStrong
import com.ui.common.theme.UIGradientBackground
import com.ui.common.theme.UIGradientBottom
import com.ui.common.theme.UIGradientTop
import com.ui.common.theme.UIIsDarkTheme
import com.ui.common.theme.UIRadiusCard
import com.ui.common.theme.UIRadiusControl
import com.ui.common.theme.uiCard
import com.ui.common.theme.uiControl
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 沉浸式智能体资料页：模糊头图渐变 + 居中头像与短标签 + 双列概览卡 + 主操作按钮。
 */
@Composable
fun UIFriendInfoScreen(
    friendName: String,
    role: String,
    model: String,
    brand: String,
    company: String,
    prompt: String,
    thinkingEnabled: Boolean,
    messageCount: Int,
    avatarPath: String?,
    balance: UIBalanceState? = null,
    onBack: () -> Unit,
    onChangeAvatar: (ByteArray) -> Unit,
    onRefreshBalance: () -> Unit = {},
    onEdit: () -> Unit,
    voiceLabel: String? = null,
    live2dSkinLabel: String? = null,
) {
    var cropUri by remember { mutableStateOf<Uri?>(null) }
    val avatarPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) cropUri = uri
    }
    val pickAvatar: () -> Unit = {
        avatarPicker.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    val avatarBitmap = rememberAvatarBitmap(avatarPath)
    val accentBg = getRandomColor(friendName.ifBlank { "?" })
    val topFade = UIGradientTop
    val bottomFade = UIGradientBottom
    val dark = UIIsDarkTheme

    UIGradientBackground {
        Box(modifier = Modifier.fillMaxSize()) {
            // 顶部沉浸式同源背景（带头像时用模糊头图向下渐隐）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
            ) {
                if (avatarBitmap != null) {
                    val blurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        Modifier.blur(28.dp)
                    } else {
                        Modifier
                    }
                    Image(
                        bitmap = avatarBitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .then(blurModifier)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = if (dark) 0.42f else 0.25f),
                                        topFade.copy(alpha = 0.78f),
                                        bottomFade
                                    )
                                )
                            )
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        accentBg.copy(alpha = if (dark) 0.28f else 0.48f),
                                        topFade.copy(alpha = 0.85f),
                                        bottomFade
                                    )
                                )
                            )
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .pageInsetsTop()
                    .verticalScroll(rememberScrollState())
            ) {
                // 悬浮顶部返回 & 编辑按钮
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    UICircleIconButton(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        onClick = onBack,
                        containerColor = UIGlassSurfaceStrong.copy(alpha = 0.88f)
                    )
                    UICircleIconButton(
                        icon = Icons.Filled.Edit,
                        contentDescription = "编辑",
                        onClick = onEdit,
                        containerColor = UIGlassSurfaceStrong.copy(alpha = 0.88f)
                    )
                }

                Spacer(Modifier.height(6.dp))

                // 居中主档案：大头像 + 名字 + 模型短徽章 + 角色
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(contentAlignment = Alignment.BottomEnd) {
                        UIAvatar(
                            name = friendName,
                            avatarPath = avatarPath,
                            size = 92.dp,
                            shape = CircleShape,
                            modifier = Modifier
                                .border(2.5.dp, Color.White.copy(alpha = 0.85f), CircleShape)
                                .clickable(onClick = pickAvatar)
                        )
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(UIActionBrush)
                                .border(1.5.dp, UIGlassSurfaceStrong, CircleShape)
                                .clickable(onClick = pickAvatar),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PhotoCamera,
                                contentDescription = "更换头像",
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = friendName,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = UIFriendBarTitleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = shortModelTag(model),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = UIAtelierJade,
                            maxLines = 1,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(UIAtelierJadeBg)
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }

                    val subtitleText = listOf(role, company.ifBlank { brand })
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                    if (subtitleText.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = subtitleText,
                            fontSize = 13.sp,
                            color = UIFriendBarItemMetaColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(Modifier.height(18.dp))

                    // 双列毛玻璃数据卡
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .uiCard(
                                shape = RoundedCornerShape(18.dp),
                                color = UIGlassSurfaceStrong.copy(alpha = 0.88f),
                                elevation = 4.dp
                            )
                            .padding(vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "$messageCount",
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,
                                color = UIFriendBarTitleColor
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "累计对话",
                                fontSize = 11.5.sp,
                                color = UIFriendBarItemMetaColor
                            )
                        }
                        Box(
                            modifier = Modifier
                                .width(0.75.dp)
                                .height(28.dp)
                                .background(UIGlassStroke)
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = if (thinkingEnabled) "深度思考" else "标准模式",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (thinkingEnabled) UIAtelierJade else UIFriendBarTitleColor
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "推理模式",
                                fontSize = 11.5.sp,
                                color = UIFriendBarItemMetaColor
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    // 主操作栏：更换头像按钮 + 「开始聊天」
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .uiControl(shape = RoundedCornerShape(14.dp), color = UIGlassSurfaceStrong)
                                .clickable(onClick = pickAvatar),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PhotoCamera,
                                contentDescription = "更换头像",
                                tint = UIFriendBarTitleColor,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .shadow(
                                    elevation = 8.dp,
                                    shape = RoundedCornerShape(14.dp),
                                    clip = false,
                                    ambientColor = UIBlobBlue,
                                    spotColor = UIBlobBlue
                                )
                                .clip(RoundedCornerShape(14.dp))
                                .background(UIActionBrush)
                                .clickable(onClick = onBack),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "开始对话",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                    }
                }

                Spacer(Modifier.height(20.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .pageInsetsBottom(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SectionCard(title = "配置") {
                        InfoRow(label = "服务商", value = company.ifBlank { brand })
                        if (brand.isNotBlank() && brand != company) {
                            InfoRow(label = "品牌", value = brand)
                        }
                        InfoRow(label = "模型", value = model, mono = true)
                        if (!voiceLabel.isNullOrBlank()) {
                            InfoRow(label = "朗读音色", value = voiceLabel)
                        }
                        if (!live2dSkinLabel.isNullOrBlank()) {
                            InfoRow(label = "形象皮套", value = live2dSkinLabel)
                        }
                    }

                    SectionCard(title = "服务商额度") {
                        BalanceBlock(state = balance, onRefresh = onRefreshBalance)
                    }

                    if (prompt.isNotBlank()) {
                        SectionCard(title = "角色设定") {
                            Text(
                                text = prompt,
                                fontSize = 13.sp,
                                lineHeight = 20.sp,
                                color = UIFriendBarItemSubtitleColor,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    Spacer(Modifier.height(20.dp))
                }
            }
        }
    }

    val pendingCrop = cropUri
    if (pendingCrop != null) {
        UIAvatarCropDialog(
            uri = pendingCrop,
            onCancel = { cropUri = null },
            onConfirm = { bytes ->
                cropUri = null
                onChangeAvatar(bytes)
            }
        )
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .uiCard(shape = RoundedCornerShape(UIRadiusCard))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = title,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = UIFriendBarItemMetaColor,
            style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
        )
        content()
    }
}

@Composable
private fun InfoRow(label: String, value: String, mono: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(UIFieldFill)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = UIFriendBarItemMetaColor,
            modifier = Modifier.widthIn(min = 56.dp)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = if (mono) FontWeight.Medium else FontWeight.Normal,
            color = UIFriendBarItemTitleColor,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun BalanceBlock(state: UIBalanceState?, onRefresh: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            when {
                state == null || state.status == UIBalanceStatus.Idle ->
                    Text(
                        text = "未查询",
                        fontSize = 12.sp,
                        color = UIFriendBarItemSubtitleColor
                    )

                state.status == UIBalanceStatus.Loading ->
                    Text(
                        text = "查询中…",
                        fontSize = 12.sp,
                        color = UIFriendBarItemSubtitleColor
                    )

                state.status == UIBalanceStatus.Unsupported ->
                    Text(
                        text = state.message ?: "不支持余额查询",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = UIFriendBarItemMetaColor
                    )

                state.status == UIBalanceStatus.Failed ->
                    Text(
                        text = state.message ?: "查询失败",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = UIFriendBarRed
                    )

                else -> {
                    Text(
                        text = state.headline,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = balanceToneColor(state.tone)
                    )
                    state.details.forEach { line ->
                        Text(
                            text = line,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = UIFriendBarItemSubtitleColor
                        )
                    }
                    if (state.fetchedAt > 0L) {
                        Text(
                            text = "更新于 ${formatBalanceTime(state.fetchedAt)}",
                            fontSize = 11.sp,
                            color = UIFriendBarItemMetaColor
                        )
                    }
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = "刷新",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = UIFriendBarCreateButtonText,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clickable { onRefresh() }
                .padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun balanceToneColor(tone: UIBalanceTone): Color = when (tone) {
    UIBalanceTone.Normal -> UIFriendBarTitleColor
    UIBalanceTone.Low -> UIAtelierBrass
    UIBalanceTone.Empty -> UIFriendBarRed
    UIBalanceTone.Unlimited -> UIAtelierJade
}

private fun formatBalanceTime(millis: Long): String =
    SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(millis))
