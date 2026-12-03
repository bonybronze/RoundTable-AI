package com.ui.home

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ui.common.pageInsetsBottom
import com.ui.common.pageInsetsTop
import com.ui.common.theme.UIAtelierJade
import com.ui.common.theme.UIAtelierJadeBg
import com.ui.common.theme.UIAtelierSand
import com.ui.common.theme.UIFloatingBottomBarHeight
import com.ui.common.theme.UIFriendBarItemMetaColor
import com.ui.common.theme.UIFriendBarItemSubtitleColor
import com.ui.common.theme.UIFriendBarOnlineGreen
import com.ui.common.theme.UIFriendBarTagBgBlue
import com.ui.common.theme.UIFriendBarTagTextBlue
import com.ui.common.theme.UIFriendBarTitleColor
import com.ui.common.theme.UIGlassStroke
import com.ui.common.theme.UIGlassSurfaceStrong
import com.ui.common.theme.UIGradientBackground
import com.ui.common.theme.UIHomeHeaderBar
import com.ui.common.theme.UIRadiusCard
import com.ui.common.theme.UITopBar
import com.ui.common.theme.uiCard

/**
 * 设置首页：清晰分组入口，无冗长说明。
 */
@Composable
fun UISettingsHomePage(
    state: UIModelSettingsState,
    onBack: () -> Unit,
    onOpenModel: () -> Unit,
    onOpenTts: () -> Unit,
    onThemeModeSelect: (String) -> Unit = {},
    embeddedInHome: Boolean = false,
    userAvatarPath: String? = null,
    onPickUserAvatar: () -> Unit = {},
) {
    var showNoticesDialog by remember { mutableStateOf(false) }

    UIGradientBackground(modifier = Modifier.pageInsetsTop()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(if (embeddedInHome) Modifier else Modifier.pageInsetsBottom())
        ) {
            if (embeddedInHome) {
                UIHomeHeaderBar(
                    title = "设置",
                    userAvatarPath = userAvatarPath,
                    onAvatarClick = onPickUserAvatar,
                )
            } else {
                UITopBar(title = "设置", onBack = onBack)
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "服务与凭证",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                    color = UIFriendBarItemMetaColor,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )

                val model = state.selectedProvider
                val modelSummary = when {
                    model == null -> "配置 API Key 与默认模型"
                    state.selectedModel.isBlank() -> model.name
                    else -> "${model.name} · ${state.selectedModel}"
                }
                SettingsEntry(
                    badge = "模",
                    badgeBg = UIFriendBarTagBgBlue,
                    badgeTint = UIFriendBarTagTextBlue,
                    title = "模型与密钥",
                    subtitle = modelSummary,
                    configured = model?.hasKey == true,
                    onClick = onOpenModel
                )

                val tts = state.tts.selected
                SettingsEntry(
                    badge = "声",
                    badgeBg = UIAtelierJadeBg,
                    badgeTint = UIAtelierJade,
                    title = "语音朗读（TTS）",
                    subtitle = if (tts == null) {
                        "配置云端朗读凭证并测试连通"
                    } else {
                        tts.name
                    },
                    configured = tts?.hasKey == true,
                    onClick = onOpenTts
                )

                Spacer(Modifier.height(4.dp))
                Text(
                    text = "外观与显示",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                    color = UIFriendBarItemMetaColor,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                ThemeModeCard(
                    selectedId = state.themeModeId,
                    onSelect = onThemeModeSelect
                )

                Spacer(Modifier.height(4.dp))
                Text(
                    text = "关于与许可",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                    color = UIFriendBarItemMetaColor,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                SettingsEntry(
                    badge = "声",
                    badgeBg = UIAtelierSand,
                    badgeTint = UIFriendBarTitleColor,
                    title = "第三方许可与声明",
                    subtitle = "Live2D Cubism SDK、PixiJS 等开源与合规声明",
                    configured = null,
                    onClick = { showNoticesDialog = true }
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(UIAtelierJade)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "所有密钥仅保存于本机并直连所选服务商",
                        fontSize = 11.5.sp,
                        color = UIFriendBarItemMetaColor
                    )
                }

                Spacer(Modifier.height(if (embeddedInHome) UIFloatingBottomBarHeight else 20.dp))
            }
        }
    }

    if (showNoticesDialog) {
        ThirdPartyNoticesDialog(onDismiss = { showNoticesDialog = false })
    }
}

@Composable
private fun SettingsEntry(
    badge: String,
    badgeBg: Color,
    badgeTint: Color,
    title: String,
    subtitle: String,
    configured: Boolean?,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .uiCard(shape = RoundedCornerShape(UIRadiusCard), elevation = 2.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(badgeBg),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = badge,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                color = badgeTint
            )
        }
        Spacer(Modifier.width(13.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = UIFriendBarTitleColor
                )
                if (configured != null) {
                    Spacer(Modifier.width(8.dp))
                    if (configured) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(UIAtelierJadeBg)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .background(UIFriendBarOnlineGreen, CircleShape)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "已配置",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = UIAtelierJade
                            )
                        }
                    } else {
                        Text(
                            text = "待配置",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = UIFriendBarItemMetaColor,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(UIAtelierSand)
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = UIFriendBarItemSubtitleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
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
private fun ThemeModeCard(
    selectedId: String,
    onSelect: (String) -> Unit,
) {
    val options = listOf(
        Triple("system", "跟随系统", Color(0xFF8C8277)),
        Triple("light", "浅色宣纸", Color(0xFFF4EFE6)),
        Triple("dark", "深色曜石", Color(0xFF28221D)),
        Triple("starry", "星辰科技", Color(0xFF22D3EE)),
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .uiCard(shape = RoundedCornerShape(UIRadiusCard), elevation = 2.dp)
            .padding(horizontal = 15.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "主题风格",
            fontSize = 15.5.sp,
            fontWeight = FontWeight.Bold,
            color = UIFriendBarTitleColor
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(UIAtelierSand)
                .padding(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.chunked(2).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    rowItems.forEach { (id, label, swatch) ->
                        val selected = selectedId == id
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) UIGlassSurfaceStrong else Color.Transparent)
                                .then(
                                    if (selected) {
                                        Modifier.border(0.75.dp, UIGlassStroke, RoundedCornerShape(10.dp))
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable { onSelect(id) }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val swatchBrush = if (id == "starry") {
                                Brush.linearGradient(
                                    listOf(Color(0xFF22D3EE), Color(0xFF3B82F6), Color(0xFFEC4899), Color(0xFF8B5CF6))
                                )
                            } else {
                                SolidColor(swatch)
                            }
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(swatchBrush)
                                    .border(0.6.dp, UIGlassStroke, CircleShape)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = label,
                                fontSize = 12.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) UIFriendBarTagTextBlue else UIFriendBarItemSubtitleColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThirdPartyNoticesDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "第三方许可与声明",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = UIFriendBarTitleColor
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NoticeBlock(
                    title = "Live2D Cubism SDK Core",
                    body = "Copyright © Live2D Inc. All rights reserved.\n遵循 Live2D Proprietary Software License Agreement。源码仓库不直接分发专有运行时，仅随已构建应用按许可条款使用；“Live2D” 与 “Cubism” 为 Live2D Inc. 商标。"
                )
                NoticeBlock(
                    title = "PixiJS (v6.5.10)",
                    body = "Copyright (c) 2013-2023 Mathew Groves, Chad Engler\nLicensed under the MIT License."
                )
                NoticeBlock(
                    title = "pixi-live2d-display (v0.4.0)",
                    body = "Copyright (c) 2020 guansss\nLicensed under the MIT License."
                )
                NoticeBlock(
                    title = "Three.js (v0.170.0) & @pixiv/three-vrm (v3.6.1)",
                    body = "Copyright © three.js authors / Copyright (c) 2019-2024 pixiv Inc.\nLicensed under the MIT License."
                )
                NoticeBlock(
                    title = "内置 Live2D 模型资源",
                    body = "内置角色模型均由本项目制作（MOC3 v5），人物造型为对应大模型拟人化主题创作，非官方品牌角色，也不包含 Live2D 官方示例模型。"
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭")
            }
        }
    )
}

@Composable
private fun NoticeBlock(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = UIFriendBarTitleColor
        )
        Text(
            text = body,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = UIFriendBarItemSubtitleColor
        )
    }
}
