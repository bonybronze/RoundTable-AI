package com.ui.home

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ui.agent.data.UIPriceTone
import com.ui.common.pageInsetsBottom
import com.ui.common.pageInsetsTop
import com.ui.common.theme.UIActionBrush
import com.ui.common.theme.UIAtelierBrass
import com.ui.common.theme.UIAtelierJade
import com.ui.common.theme.UIDialogButtons
import com.ui.common.theme.UIFriendBarCreateButtonBg
import com.ui.common.theme.UIFriendBarCreateButtonText
import com.ui.common.theme.UIFriendBarGray
import com.ui.common.theme.UIFriendBarItemMetaColor
import com.ui.common.theme.UIFriendBarItemSubtitleColor
import com.ui.common.theme.UIFriendBarOnlineGreen
import com.ui.common.theme.UIFriendBarRed
import com.ui.common.theme.UIFriendBarTagBgBlue
import com.ui.common.theme.UIFriendBarTagTextBlue
import com.ui.common.theme.UIFriendBarTitleColor
import com.ui.common.theme.UIGlassStroke
import com.ui.common.theme.UIGlassSurfaceStrong
import com.ui.common.theme.UIGradientBackground
import com.ui.common.theme.UIIosDialog
import com.ui.common.theme.UIRadiusCard
import com.ui.common.theme.UIRadiusControl
import com.ui.common.theme.UISheetDialog
import com.ui.common.theme.UITopBar
import com.ui.common.theme.uiCard
import com.ui.common.theme.uiControl

/**
 * 第一级：模型服务商总览页（只列官方厂商与聚合/自定义接口，点选后进入各自的配置详情页）。
 */
@Composable
fun UIModelProvidersPage(
    state: UIModelSettingsState,
    onBack: () -> Unit,
    onOpenProvider: (String) -> Unit,
    onAddCustom: () -> Unit,
    onDeleteCustom: (String) -> Unit,
    onAcknowledgeDisclaimer: () -> Unit = {},
) {
    var pendingDelete by remember { mutableStateOf<UIProviderOption?>(null) }

    if (state.keyDisclaimerLoaded && !state.keyDisclaimerAccepted) {
        ApiKeyDisclaimerDialog(onAcknowledge = onAcknowledgeDisclaimer)
    }

    pendingDelete?.let { option ->
        val customId = option.customId
        UIIosDialog(
            title = "删除「${option.name}」",
            subtitle = "将移除此接口与已保存密钥，使用该接口的好友需重选模型。",
            dismissible = true,
            onDismiss = { pendingDelete = null },
            actions = {
                UIDialogButtons(
                    confirmText = "删除",
                    confirmColor = UIFriendBarRed,
                    onConfirm = {
                        if (customId != null) onDeleteCustom(customId)
                        pendingDelete = null
                    },
                    onCancel = { pendingDelete = null }
                )
            }
        )
    }

    UIGradientBackground(modifier = Modifier.pageInsetsTop()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .pageInsetsBottom()
        ) {
            UITopBar(
                title = "模型与密钥",
                onBack = onBack,
                actions = {
                    Text(
                        text = "+ 新增接口",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = UIFriendBarCreateButtonText,
                        modifier = Modifier
                            .clip(RoundedCornerShape(UIRadiusControl))
                            .background(UIFriendBarCreateButtonBg)
                            .clickable(onClick = onAddCustom)
                            .padding(horizontal = 11.dp, vertical = 6.dp)
                    )
                }
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Spacer(Modifier.height(6.dp))
                val officialOptions = state.providers.filterNot { it.isGateway }
                val gatewayOptions = state.providers.filter { it.isGateway }

                SectionLabel("官方厂商")
                officialOptions.forEach { provider ->
                    ProviderRow(
                        option = provider,
                        onClick = { onOpenProvider(provider.id) }
                    )
                }

                if (gatewayOptions.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    SectionLabel("聚合与自定义接口")
                    gatewayOptions.forEach { provider ->
                        ProviderRow(
                            option = provider,
                            onClick = { onOpenProvider(provider.id) },
                            onDelete = provider.customId?.let { { pendingDelete = provider } }
                        )
                    }
                }

                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/**
 * 第二级：单个服务商配置页（凭证、地址、验证、弹窗管理分组与默认模型）。
 */
@Composable
fun UIModelSettingsPage(
    state: UIModelSettingsState,
    onBack: () -> Unit,
    onProviderSelect: (String) -> Unit = {},
    onKeyChange: (String) -> Unit,
    onAccessKeyIdChange: (String) -> Unit = { },
    onAccessKeySecretChange: (String) -> Unit = { },
    onBaseUrlChange: (String) -> Unit,
    onModelSelect: (String) -> Unit,
    onSave: () -> Unit,
    onOpenConsole: (String) -> Unit = {},
    onClearKey: () -> Unit = {},
    onRefreshPrice: () -> Unit = {},
    onAddCustom: () -> Unit = {},
    onDeleteCustom: (String) -> Unit = {},
    onCustomNameChange: (String) -> Unit = {},
    onRenameCustom: () -> Unit = {},
    onGroupSelect: (String) -> Unit = {},
    onAddGroup: (name: String, apiKey: String) -> Unit = { _, _ -> },
    onDeleteGroup: (String) -> Unit = {},
    onRenameGroup: (groupId: String, newName: String) -> Unit = { _, _ -> },
) {
    var keyVisible by remember { mutableStateOf(false) }
    var accessKeyIdVisible by remember { mutableStateOf(false) }
    var accessKeySecretVisible by remember { mutableStateOf(false) }
    var showAddGroupDialog by remember { mutableStateOf(false) }
    var pendingRenameGroup by remember { mutableStateOf<UIProviderGroup?>(null) }
    var pendingDeleteGroup by remember { mutableStateOf<UIProviderGroup?>(null) }
    var showModelSheet by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf(false) }

    val provider = state.selectedProvider

    if (pendingDelete && provider?.customId != null) {
        UIIosDialog(
            title = "删除「${provider.name}」",
            subtitle = "将移除此接口与已保存密钥。",
            dismissible = true,
            onDismiss = { pendingDelete = false },
            actions = {
                UIDialogButtons(
                    confirmText = "删除",
                    confirmColor = UIFriendBarRed,
                    onConfirm = {
                        pendingDelete = false
                        onDeleteCustom(provider.customId)
                        onBack()
                    },
                    onCancel = { pendingDelete = false }
                )
            }
        )
    }

    if (showAddGroupDialog && provider?.customId != null) {
        val hasValidBaseUrl = state.baseUrlInput.isNotBlank() || provider.baseUrl.isNotBlank()
        AddGroupDialog(
            existingNames = state.groups.map { it.name },
            hasBaseUrl = hasValidBaseUrl,
            onConfirm = { name, apiKey ->
                showAddGroupDialog = false
                onAddGroup(name, apiKey)
            },
            onDismiss = { showAddGroupDialog = false },
        )
    }

    pendingRenameGroup?.let { group ->
        RenameGroupDialog(
            initialName = group.name,
            existingNames = state.groups.filter { it.id != group.id }.map { it.name },
            onConfirm = { newName ->
                pendingRenameGroup = null
                onRenameGroup(group.id, newName)
            },
            onDismiss = { pendingRenameGroup = null },
        )
    }

    pendingDeleteGroup?.let { group ->
        UIIosDialog(
            title = "删除分组「${group.name}」",
            subtitle = "将移除此分组的密钥与模型缓存，使用该分组的好友需重新选择模型。",
            dismissible = true,
            onDismiss = { pendingDeleteGroup = null },
            actions = {
                UIDialogButtons(
                    confirmText = "删除",
                    confirmColor = UIFriendBarRed,
                    onConfirm = {
                        pendingDeleteGroup = null
                        onDeleteGroup(group.id)
                    },
                    onCancel = { pendingDeleteGroup = null },
                )
            }
        )
    }

    if (showModelSheet) {
        DefaultModelPickerSheet(
            models = state.pricedModels.ifEmpty { state.models.map { UISettingsModel(id = it) } },
            selected = state.selectedModel,
            canRefreshPrice = state.canRefreshPrice,
            isRefreshingPrice = state.isRefreshingPrice,
            priceHint = state.priceRefreshHint,
            priceIsSnapshot = state.priceIsSnapshot,
            priceSnapshotDate = state.priceSnapshotDate,
            onRefreshPrice = onRefreshPrice,
            onSelect = { model ->
                onModelSelect(model)
                showModelSheet = false
            },
            onDismiss = { showModelSheet = false }
        )
    }

    UIGradientBackground(modifier = Modifier.pageInsetsTop()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .pageInsetsBottom()
        ) {
            UITopBar(
                title = provider?.name ?: "服务商配置",
                onBack = onBack,
                actions = {
                    if (provider?.customId != null) {
                        Text(
                            text = "删除",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = UIFriendBarRed,
                            modifier = Modifier
                                .clip(RoundedCornerShape(UIRadiusControl))
                                .clickable { pendingDelete = true }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    } else if (provider != null) {
                        Text(
                            text = "控制台 →",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = UIFriendBarCreateButtonText,
                            modifier = Modifier
                                .clip(RoundedCornerShape(UIRadiusControl))
                                .clickable { onOpenConsole(provider.id) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
            ) {
                if (provider != null) {
                    if (provider.customId != null) {
                        Spacer(Modifier.height(14.dp))
                        SectionLabel("接口名称")
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(modifier = Modifier.weight(1f)) {
                                PlainField(
                                    value = state.customNameInput,
                                    onValueChange = onCustomNameChange,
                                    placeholder = "自定义名称（留空自动识别）",
                                    keyboardType = KeyboardType.Text
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "保存",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = UIFriendBarCreateButtonText,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(UIRadiusControl))
                                    .background(UIFriendBarCreateButtonBg)
                                    .clickable { onRenameCustom() }
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }

                        Spacer(Modifier.height(16.dp))
                        TokenGroupsSection(
                            groups = state.groups,
                            selectedGroupId = state.selectedGroup?.id.orEmpty(),
                            onGroupSelect = onGroupSelect,
                            onAddClick = { showAddGroupDialog = true },
                            onRenameClick = { pendingRenameGroup = it },
                            onDeleteClick = { pendingDeleteGroup = it },
                        )
                    }

                    val activeGroup = if (provider.customId != null) state.selectedGroup else null
                    val effectiveHasKey = activeGroup?.hasKey ?: provider.hasKey
                    val effectiveMaskedKey = activeGroup?.maskedKey ?: provider.maskedKey

                    Spacer(Modifier.height(16.dp))
                    SectionLabel(
                        if (activeGroup != null && state.groups.size > 1) {
                            "API Key（${activeGroup.name}）"
                        } else {
                            "API Key"
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                    KeyField(
                        value = state.keyInput,
                        onValueChange = onKeyChange,
                        visible = keyVisible,
                        onToggleVisible = { keyVisible = !keyVisible },
                        placeholder = if (effectiveHasKey) {
                            "已保存 $effectiveMaskedKey，留空保持不变"
                        } else {
                            "粘贴 API Key"
                        }
                    )

                    if (provider.accessKeyLabel != null) {
                        Spacer(Modifier.height(14.dp))
                        SectionLabel("${provider.accessKeyLabel}（查额度用）")
                        Spacer(Modifier.height(8.dp))
                        KeyField(
                            value = state.accessKeyIdInput,
                            onValueChange = onAccessKeyIdChange,
                            visible = accessKeyIdVisible,
                            onToggleVisible = { accessKeyIdVisible = !accessKeyIdVisible },
                            placeholder = if (provider.hasAccessKey) {
                                "已保存，留空保持不变"
                            } else {
                                "Access Key ID"
                            }
                        )
                        Spacer(Modifier.height(8.dp))
                        KeyField(
                            value = state.accessKeySecretInput,
                            onValueChange = onAccessKeySecretChange,
                            visible = accessKeySecretVisible,
                            onToggleVisible = { accessKeySecretVisible = !accessKeySecretVisible },
                            placeholder = "Secret Access Key"
                        )
                    }

                    if (provider.editableBaseUrl) {
                        Spacer(Modifier.height(14.dp))
                        SectionLabel("Base URL")
                        Spacer(Modifier.height(8.dp))
                        PlainField(
                            value = state.baseUrlInput,
                            onValueChange = onBaseUrlChange,
                            placeholder = "https://your-host/v1"
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "填到 /v1 为止",
                            fontSize = 11.sp,
                            color = UIFriendBarItemMetaColor
                        )
                    }

                    if (effectiveHasKey) {
                        Spacer(Modifier.height(10.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Text(
                                text = if (activeGroup != null && state.groups.size > 1) {
                                    "清除当前分组 Key"
                                } else {
                                    "清除已保存 Key"
                                },
                                fontSize = 12.sp,
                                color = UIFriendBarRed,
                                modifier = Modifier.clickable { onClearKey() }
                            )
                        }
                    }
                }

                state.verifyResult?.let { result ->
                    Spacer(Modifier.height(14.dp))
                    VerifyBanner(result)
                }

                if (state.models.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    SectionLabel("默认模型")
                    Spacer(Modifier.height(8.dp))
                    val currentPriced = state.pricedModels.firstOrNull { it.id == state.selectedModel }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .uiCard(shape = RoundedCornerShape(UIRadiusCard), elevation = 2.dp)
                            .clickable { showModelSheet = true }
                            .padding(horizontal = 15.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = state.selectedModel.ifBlank { "选择默认模型" },
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = UIFriendBarTitleColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val subtitle = currentPriced?.price ?: "共 ${state.models.size} 个可用模型"
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = subtitle,
                                fontSize = 11.5.sp,
                                color = currentPriced?.let { settingsPriceToneColor(it.tone) }
                                    ?: UIFriendBarItemMetaColor
                            )
                        }
                        Text(
                            text = "更换",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = UIFriendBarTagTextBlue
                        )
                        Spacer(Modifier.width(2.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = UIFriendBarItemMetaColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                state.error?.let { error ->
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = error,
                        fontSize = 12.sp,
                        color = UIFriendBarRed
                    )
                }

                Spacer(Modifier.height(22.dp))
                SaveButton(
                    enabled = state.canSave,
                    loading = state.isVerifying || state.isLoadingModels,
                    onClick = onSave
                )

                Spacer(Modifier.height(28.dp))
            }
        }
    }
}

@Composable
private fun TokenGroupsSection(
    groups: List<UIProviderGroup>,
    selectedGroupId: String,
    onGroupSelect: (String) -> Unit,
    onAddClick: () -> Unit,
    onRenameClick: (UIProviderGroup) -> Unit,
    onDeleteClick: (UIProviderGroup) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.weight(1f)) {
                SectionLabel("令牌分组（${groups.size}）")
            }
            Text(
                text = "+ 添加分组",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = UIFriendBarCreateButtonText,
                modifier = Modifier
                    .clip(RoundedCornerShape(UIRadiusControl))
                    .background(UIFriendBarCreateButtonBg)
                    .clickable(onClick = onAddClick)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }

        groups.forEach { group ->
            val selected = group.id == selectedGroupId
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .uiCard(
                        shape = RoundedCornerShape(UIRadiusControl),
                        color = if (selected) UIFriendBarTagBgBlue else UIGlassSurfaceStrong,
                        borderColor = if (selected) UIFriendBarTagTextBlue.copy(alpha = 0.45f) else UIGlassStroke,
                        elevation = if (selected) 2.dp else 0.dp,
                    )
                    .clickable { onGroupSelect(group.id) }
                    .padding(horizontal = 13.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .background(
                            color = if (group.hasKey) UIFriendBarOnlineGreen else UIFriendBarGray,
                            shape = CircleShape,
                        )
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = group.name,
                            fontSize = 13.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) UIFriendBarTagTextBlue else UIFriendBarTitleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (selected) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "当前",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                color = UIFriendBarTagTextBlue,
                                modifier = Modifier
                                    .background(
                                        color = Color.White.copy(alpha = 0.72f),
                                        shape = RoundedCornerShape(6.dp),
                                    )
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    val keyLabel = if (group.hasKey && group.maskedKey.isNotBlank()) group.maskedKey else "未设置密钥"
                    val modelLabel = if (group.modelCount > 0) "${group.modelCount} 个模型" else "未拉取模型"
                    Text(
                        text = "$keyLabel · $modelLabel",
                        fontSize = 11.5.sp,
                        color = UIFriendBarItemMetaColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "改名",
                    fontSize = 12.sp,
                    color = UIFriendBarTagTextBlue,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onRenameClick(group) }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
                if (groups.size > 1) {
                    Text(
                        text = "删除",
                        fontSize = 12.sp,
                        color = UIFriendBarRed,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onDeleteClick(group) }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AddGroupDialog(
    existingNames: List<String>,
    hasBaseUrl: Boolean,
    onConfirm: (name: String, apiKey: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    var keyVisible by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }

    UIIosDialog(
        title = "添加分组",
        subtitle = "同网关下按不同密钥拆分模型权限与配额。",
        dismissible = true,
        onDismiss = onDismiss,
        actions = {
            UIDialogButtons(
                confirmText = if (hasBaseUrl && apiKey.isNotBlank()) "添加并测试" else "添加",
                onConfirm = {
                    val trimmedName = name.trim().take(20)
                    val err = validateGroupName(trimmedName, existingNames, allowBlank = true)
                    if (err != null) {
                        localError = err
                        return@UIDialogButtons
                    }
                    onConfirm(trimmedName, apiKey.trim())
                },
                onCancel = onDismiss,
            )
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("分组名称")
            PlainField(
                value = name,
                onValueChange = {
                    name = it
                    localError = null
                },
                placeholder = "如：VIP / Claude / 备用（留空自动命名）",
                keyboardType = KeyboardType.Text,
            )
            Spacer(Modifier.height(2.dp))
            SectionLabel("API Key")
            KeyField(
                value = apiKey,
                onValueChange = {
                    apiKey = it
                    localError = null
                },
                visible = keyVisible,
                onToggleVisible = { keyVisible = !keyVisible },
                placeholder = "粘贴该分组的 API Key（可先留空）",
            )
            Text(
                text = if (hasBaseUrl) {
                    "填好密钥后点击确认，将保存密钥并自动拉取该分组可用模型。"
                } else {
                    "可先保存分组与密钥，稍后在页面中填写 Base URL 再测试连接。"
                },
                fontSize = 11.sp,
                lineHeight = 16.sp,
                color = UIFriendBarItemMetaColor,
            )
            localError?.let { err ->
                Text(
                    text = err,
                    fontSize = 12.sp,
                    color = UIFriendBarRed,
                )
            }
        }
    }
}

@Composable
private fun RenameGroupDialog(
    initialName: String,
    existingNames: List<String>,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var localError by remember { mutableStateOf<String?>(null) }

    UIIosDialog(
        title = "重命名分组",
        dismissible = true,
        onDismiss = onDismiss,
        actions = {
            UIDialogButtons(
                confirmText = "保存",
                onConfirm = {
                    val trimmed = name.trim().take(20)
                    val err = validateGroupName(trimmed, existingNames, allowBlank = false)
                    if (err != null) {
                        localError = err
                    } else {
                        onConfirm(trimmed)
                    }
                },
                onCancel = onDismiss,
            )
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PlainField(
                value = name,
                onValueChange = {
                    name = it
                    localError = null
                },
                placeholder = "如：默认 / VIP / Claude",
                keyboardType = KeyboardType.Text,
            )
            localError?.let { err ->
                Text(
                    text = err,
                    fontSize = 12.sp,
                    color = UIFriendBarRed,
                )
            }
        }
    }
}

/** 校验添加或重命名分组时的名称输入，防止重名或空名覆盖。 */
internal fun validateGroupName(
    name: String,
    existingNames: List<String>,
    allowBlank: Boolean,
): String? {
    val trimmed = name.trim().take(20)
    if (trimmed.isEmpty()) {
        return if (allowBlank) null else "分组名称不能为空"
    }
    if (existingNames.any { it.equals(trimmed, ignoreCase = true) }) {
        return "分组名「$trimmed」已存在"
    }
    return null
}

@Composable
private fun DefaultModelPickerSheet(
    models: List<UISettingsModel>,
    selected: String,
    canRefreshPrice: Boolean,
    isRefreshingPrice: Boolean,
    priceHint: String?,
    priceIsSnapshot: Boolean,
    priceSnapshotDate: String?,
    onRefreshPrice: () -> Unit,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(models, query) {
        if (query.isBlank()) models else models.filter { it.id.contains(query.trim(), ignoreCase = true) }
    }

    UISheetDialog(
        title = "选择默认模型（${models.size}）",
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    PlainField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = "搜索模型名称",
                        keyboardType = KeyboardType.Text
                    )
                }
                if (canRefreshPrice) {
                    Text(
                        text = if (isRefreshingPrice) "更新中" else "刷新价格",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = UIFriendBarTagTextBlue,
                        modifier = Modifier
                            .clip(RoundedCornerShape(UIRadiusControl))
                            .background(UIFriendBarTagBgBlue)
                            .clickable(enabled = !isRefreshingPrice, onClick = onRefreshPrice)
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                    )
                }
            }
            if (priceHint != null) {
                Text(
                    text = priceHint,
                    fontSize = 11.sp,
                    color = if (priceHint.startsWith("刷新失败")) UIFriendBarRed else UIFriendBarOnlineGreen
                )
            }
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
            ) {
                items(filtered, key = { it.id }) { model ->
                    val isSelected = model.id == selected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(UIRadiusControl))
                            .background(if (isSelected) UIFriendBarTagBgBlue.copy(alpha = 0.6f) else Color.Transparent)
                            .clickable { onSelect(model.id) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = model.id,
                                fontSize = 12.5.sp,
                                color = if (isSelected) UIFriendBarCreateButtonText else UIFriendBarTitleColor,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val price = model.price
                            if (price != null) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = price,
                                    fontSize = 11.sp,
                                    color = settingsPriceToneColor(model.tone)
                                )
                            }
                        }
                        if (isSelected) {
                            Text(text = "✓", fontSize = 13.sp, color = UIFriendBarCreateButtonText)
                        }
                    }
                }
            }
            if (priceIsSnapshot && priceSnapshotDate != null) {
                Text(
                    text = "参考价格更新于 $priceSnapshotDate（每百万 token）",
                    fontSize = 11.sp,
                    color = UIFriendBarItemMetaColor
                )
            }
        }
    }
}

/**
 * API Key 使用前的合规免责提醒（确认一次后记住，不再每次进入弹出）。
 */
@Composable
private fun ApiKeyDisclaimerDialog(onAcknowledge: () -> Unit) {
    UIIosDialog(
        title = "使用自己的 API Key",
        dismissible = false,
        onDismiss = {},
        actions = {
            UIDialogButtons(
                confirmText = "我已知晓",
                onConfirm = onAcknowledge,
                cancelText = null
            )
        }
    ) {
        Text(
            text = "请仅填入按量付费的 API Key。包月订阅套餐（如 Coding Plan / Token Plan）严禁用于狼人杀等多角色并发调用，违规可能触发封禁。",
            fontSize = 13.sp,
            lineHeight = 19.sp,
            color = UIFriendBarItemSubtitleColor
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        color = UIFriendBarItemSubtitleColor
    )
}

@Composable
private fun ProviderRow(
    option: UIProviderOption,
    onClick: () -> Unit,
    onDelete: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .uiCard(
                shape = RoundedCornerShape(16.dp),
                color = UIGlassSurfaceStrong,
                borderColor = UIGlassStroke,
                elevation = 2.dp
            )
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 13.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = option.name,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = UIFriendBarTitleColor
                    )
                    if (option.hasKey) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "已配置",
                            fontSize = 10.sp,
                            color = UIFriendBarTagTextBlue,
                            modifier = Modifier
                                .background(
                                    color = UIFriendBarTagBgBlue,
                                    shape = RoundedCornerShape(6.dp)
                                )
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                val metaText = if (option.customId != null && option.baseUrl.isNotBlank()) {
                    option.baseUrl
                } else if (option.hasKey && option.maskedKey.isNotBlank()) {
                    option.maskedKey
                } else {
                    option.description
                }
                if (metaText.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = metaText,
                        fontSize = 11.5.sp,
                        color = UIFriendBarItemMetaColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            if (onDelete != null) {
                Text(
                    text = "删除",
                    fontSize = 11.5.sp,
                    color = UIFriendBarRed,
                    modifier = Modifier
                        .clickable { onDelete() }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
                Spacer(Modifier.width(4.dp))
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = UIFriendBarItemMetaColor,
                modifier = Modifier.size(18.dp)
            )
        }
        if (option.customId != null && (option.groups.size > 1 || option.groups.firstOrNull()?.hasKey == true)) {
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        color = Color.White.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                option.groups.forEach { group ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(
                                    color = if (group.hasKey) UIFriendBarOnlineGreen else UIFriendBarGray,
                                    shape = CircleShape
                                )
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = group.name,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = UIFriendBarTitleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        val groupSummary = buildString {
                            append(if (group.hasKey && group.maskedKey.isNotBlank()) group.maskedKey else "未设密钥")
                            if (group.modelCount > 0) append(" · ${group.modelCount}模型")
                        }
                        Text(
                            text = groupSummary,
                            fontSize = 11.sp,
                            color = UIFriendBarItemMetaColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KeyField(
    value: String,
    onValueChange: (String) -> Unit,
    visible: Boolean,
    onToggleVisible: () -> Unit,
    placeholder: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .uiControl(
                shape = RoundedCornerShape(UIRadiusControl),
                color = UIGlassSurfaceStrong
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    fontSize = 13.sp,
                    color = UIFriendBarItemSubtitleColor.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.fillMaxWidth(),
                textStyle = TextStyle(fontSize = 13.sp, color = UIFriendBarTitleColor),
                singleLine = true,
                cursorBrush = SolidColor(UIFriendBarCreateButtonText),
                visualTransformation = if (visible) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done
                )
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = if (visible) "隐藏" else "显示",
            fontSize = 11.sp,
            color = UIFriendBarCreateButtonText,
            modifier = Modifier.clickable { onToggleVisible() }
        )
    }
}

@Composable
private fun PlainField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    keyboardType: KeyboardType = KeyboardType.Uri
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .uiControl(
                shape = RoundedCornerShape(UIRadiusControl),
                color = UIGlassSurfaceStrong
            )
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                fontSize = 13.sp,
                color = UIFriendBarItemSubtitleColor.copy(alpha = 0.65f)
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            textStyle = TextStyle(fontSize = 13.sp, color = UIFriendBarTitleColor),
            singleLine = true,
            cursorBrush = SolidColor(UIFriendBarCreateButtonText),
            keyboardOptions = KeyboardOptions(
                keyboardType = keyboardType,
                imeAction = ImeAction.Done
            )
        )
    }
}

@Composable
private fun VerifyBanner(result: UIVerifyResult) {
    val (text, color) = when (result) {
        is UIVerifyResult.Success -> {
            val message = when {
                result.mergedInto != null && result.groupName != null ->
                    "已合并至「${result.mergedInto}」分组「${result.groupName}」（${result.modelCount} 个模型）"
                result.groupName != null ->
                    "分组「${result.groupName}」已连通（${result.modelCount} 个模型）"
                result.detectedName != null ->
                    "已连通，自动命名为「${result.detectedName}」（${result.modelCount} 个模型）"
                else ->
                    "已连通，获取 ${result.modelCount} 个模型"
            }
            message to UIFriendBarOnlineGreen
        }
        is UIVerifyResult.Failure -> result.message to UIFriendBarRed
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .uiCard(shape = RoundedCornerShape(UIRadiusControl))
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .background(color = color, shape = CircleShape)
        )
        Spacer(Modifier.width(9.dp))
        Text(
            text = text,
            fontSize = 12.sp,
            color = UIFriendBarTitleColor,
            lineHeight = 17.sp
        )
    }
}

@Composable
private fun settingsPriceToneColor(tone: UIPriceTone?): Color = when (tone) {
    UIPriceTone.CHEAP -> UIAtelierJade
    UIPriceTone.NORMAL -> UIFriendBarItemMetaColor
    UIPriceTone.EXPENSIVE -> UIAtelierBrass
    null -> UIFriendBarItemMetaColor
}

@Composable
private fun SaveButton(
    enabled: Boolean,
    loading: Boolean,
    onClick: () -> Unit,
    text: String = "测试并保存",
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(
                brush = if (enabled) UIActionBrush else uiActionBrushDisabled(),
                shape = RoundedCornerShape(UIRadiusControl)
            )
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = Color.White
            )
        } else {
            Text(
                text = text,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) Color.White else UIFriendBarItemSubtitleColor
            )
        }
    }
}

@Composable
private fun uiActionBrushDisabled(): Brush = Brush.linearGradient(
    listOf(UIFriendBarGray, UIFriendBarGray)
)
