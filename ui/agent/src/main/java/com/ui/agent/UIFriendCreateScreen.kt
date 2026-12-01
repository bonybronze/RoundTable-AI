package com.ui.agent

import com.ui.common.pageInsetsBottom
import com.ui.common.pageInsetsTop
import com.ui.common.UIAvatar
import com.ui.common.UIAvatarCropDialog
import com.ui.common.rememberBytesBitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.core.ai.model.Live2DSkin
import com.core.ai.model.Live2DSkinCatalog
import com.core.persona.Persona
import com.core.persona.PersonaCategory
import com.ui.agent.data.UIModelGroup
import com.ui.agent.data.UIModelOption
import com.ui.agent.data.UIProvider
import com.ui.agent.data.UIReadyTts
import com.ui.agent.data.UIPriceTone
import com.ui.common.theme.UIActionBrush
import com.ui.common.theme.UIAtelierBrass
import com.ui.common.theme.UIAtelierJade
import com.ui.common.theme.UIAtelierSand
import com.ui.common.theme.UIBlobBlue
import com.ui.common.theme.UIChatSendDisabled
import com.ui.common.theme.UIFriendBarCreateButtonText
import com.ui.common.theme.UIFriendBarItemMetaColor
import com.ui.common.theme.UIFriendBarRed
import com.ui.common.theme.UIFriendBarSubtitleColor
import com.ui.common.theme.UIFriendBarTagBgBlue
import com.ui.common.theme.UIFriendBarTagTextBlue
import com.ui.common.theme.UIFriendBarTitleColor
import com.ui.common.theme.UIGlassStroke
import com.ui.common.theme.UIGlassSurfaceStrong
import com.ui.common.theme.UIGradientBackground
import com.ui.common.theme.UIRadiusCard
import com.ui.common.theme.UIRadiusControl
import com.ui.common.theme.UISeparator
import com.ui.common.theme.UISheetDialog
import com.ui.common.theme.UITopBar
import com.ui.common.theme.uiCard
import com.ui.common.theme.uiControl
import com.ui.common.theme.UIDialogButtons
import com.ui.common.theme.UIIosDialog
import com.core.ai.model.VoiceCatalog
import com.core.ai.model.TTSServiceCatalog

@Composable
fun UIFriendCreateScreen(
    providers: List<UIProvider>,
    selectedBrand: String,
    onBrandSelect: (String) -> Unit,
    models: List<String>,
    selectedModel: String,
    isLoadingModels: Boolean,
    onModelSelect: (String) -> Unit,
    onCancel: () -> Unit,
    onSubmit: (
        name: String,
        role: String,
        prompt: String,
        avatarBytes: ByteArray?,
        thinkingEnabled: Boolean,
        voiceId: String?,
        ttsConfigId: String?,
        live2dSkinId: String?
    ) -> Unit,
    title: String = "创建 AI 好友",
    submitLabel: String = "创建并开始聊天",
    initialName: String = "",
    initialRole: String = "",
    initialPrompt: String = "",
    initialAvatarPath: String? = null,
    initialThinking: Boolean = false,
    initialVoiceId: String? = null,
    initialTtsConfigId: String? = null,
    initialLive2dSkinId: String? = null,
    live2dSkins: List<Live2DSkin> = emptyList(),
    defaultLive2dSkinId: String? = null,
    editing: Boolean = false,
    modelLabel: String? = null,
    thinkingSwitchable: Boolean = true,
    personas: List<Persona> = emptyList(),
    personaToggleLabel: String = "从模板开始",
    /** 当前厂商是不是聚合平台（决定模型列表要不要分组、标价）。 */
    isGateway: Boolean = false,
    /** 聚合平台的模型分组，官方厂商为空。 */
    modelGroups: List<UIModelGroup> = emptyList(),
    /** 价格来自内置快照时会加一句「参考价」的注脚。 */
    priceIsSnapshot: Boolean = false,
    priceSnapshotDate: String? = null,
    /** 这个平台能不能手动刷新价格（只有抓得到定价页的聚合平台可以）。 */
    canRefreshPrice: Boolean = false,
    /** 刷新进行中，按钮转圈并禁用。 */
    isRefreshingPrice: Boolean = false,
    /** 点「刷新价格」。为空表示当前平台不支持刷新。 */
    onRefreshPrice: () -> Unit = {},
    /**
     * 试听某个音色，null = 该服务的默认音色。
     *
     * 放在建角色页而不是设置页：音色是角色属性，而且「这个音色能不能出声」
     * 只有真的合成一次才知道（精品音色要单独开通）。试听失败不影响选，
     * 但用户得当场知道换哪个能响。
     */
    onPreviewVoice: (ttsConfigId: String?, voiceId: String?) -> Unit = { _, _ -> },
    /** 正在合成试听音频。 */
    isPreviewingVoice: Boolean = false,
    /** 正在试听哪个音色；null 表示默认音色那条，配合 [isPreviewingVoice] 区分。 */
    previewingVoiceId: String? = null,
    /** 上一次试听失败的原因，换音色后由调用方清空。 */
    previewError: String? = null,
    /** 切换服务商时清掉上一次的试听报错：留着会让人以为新服务也不可用。 */
    onClearPreviewError: () -> Unit = {},
    /**
     * 批量创建：已配好 Key 的模型厂商。空表示没得随机，入口不显示。
     *
     * 传进来的只该是「能用的」——没配 Key 的厂商参与随机，建出来的角色
     * 一开口就是 401，而用户根本不会想到问题出在创建时。
     */
    batchProviders: List<UIProvider> = emptyList(),
    /** 批量创建：已配好凭证的语音服务。 */
    batchTts: List<UIReadyTts> = emptyList(),
    /**
     * 执行批量创建，返回实际建出来的数量（0 表示什么都没建）。
     *
     * 返回个数而不是 Unit：建成功了才该退出这个页面，否则用户会回到列表
     * 发现一个都没有，而表单已经被清空。
     */
    onCreateBatch: (
        count: Int,
        categories: Set<PersonaCategory>,
        brands: Set<String>,
        ttsIds: Set<String>,
        assignVoice: Boolean,
        allowPaid: Boolean
    ) -> Int = { _, _, _, _, _, _ -> 0 },
    /**
     * 一个服务商都没配时，引导用户去设置页填 Key。
     *
     * 不设默认值：漏传应该是编译错误，而不是点了没反应。
     */
    onOpenSettings: () -> Unit
) {
    var name by rememberSaveable(initialName) { mutableStateOf(initialName) }
    var role by rememberSaveable(initialRole) { mutableStateOf(initialRole) }
    var prompt by rememberSaveable(initialPrompt) { mutableStateOf(initialPrompt) }
    var thinking by rememberSaveable(initialThinking) { mutableStateOf(initialThinking) }
    var voiceId by rememberSaveable(initialVoiceId) { mutableStateOf(initialVoiceId) }
    var ttsConfigId by rememberSaveable(initialTtsConfigId) { mutableStateOf(initialTtsConfigId) }
    var live2dSkinId by rememberSaveable(initialLive2dSkinId) { mutableStateOf(initialLive2dSkinId) }
    /*
     * 内置列表里没有的音色一律当「自定义」处理——旧角色存的音色、用户从控制台
     * 抄来的复刻音色都走这条。内置列表永远追不上各家音色库（克隆音色、国际站、
     * 需要单独开通的精品音色），所以手填这条路必须在，而且要好用。
     * 手填入口在选择面板里（[UIVoicePickerSheet]），这里只判断要不要显示成「自定义」。
     */
    val voiceBuiltIn = VoiceCatalog.isBuiltIn(ttsConfigId, voiceId)
    var pickingVoice by remember { mutableStateOf(false) }
    var pickingSkin by remember { mutableStateOf(false) }
    var pickingModel by remember { mutableStateOf(false) }
    var pickingPersona by remember { mutableStateOf(false) }
    var pickingBatch by remember { mutableStateOf(false) }
    var appliedPersonaId by rememberSaveable { mutableStateOf("") }
    var pendingPersona by remember { mutableStateOf<Persona?>(null) }
    var cropUri by remember { mutableStateOf<Uri?>(null) }
    var avatarBytes by remember { mutableStateOf<ByteArray?>(null) }
    val avatarBitmap = rememberBytesBitmap(avatarBytes)
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) cropUri = uri
    }
    val canSubmit = name.isNotBlank() && selectedModel.isNotBlank()
    val selectedProvider = providers.firstOrNull { it.brand == selectedBrand }

    UIGradientBackground(modifier = Modifier.pageInsetsTop()) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            UITopBar(title = title, onBack = onCancel) {
                // 批量入口只在新建时出现：编辑已有角色没有「批量」这回事；
                // 一家模型都没配时也不出现，点进去只会是一个空面板
                if (!editing && personas.isNotEmpty() && batchProviders.isNotEmpty()) {
                    Text(
                        text = "批量",
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { pickingBatch = true }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = UIFriendBarTagTextBlue
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .uiCard(shape = RoundedCornerShape(UIRadiusCard))
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    UIAvatar(
                        name = name.ifBlank { "新" },
                        avatarPath = initialAvatarPath,
                        size = 68.dp,
                        shape = RoundedCornerShape(18.dp),
                        imageBitmap = avatarBitmap,
                        modifier = Modifier.clickable {
                            avatarPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    )
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(
                            text = if (avatarBytes == null && initialAvatarPath == null) "选择头像" else "更换头像",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = UIFriendBarTagTextBlue,
                            modifier = Modifier.clickable {
                                avatarPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        )
                    }
                }

                if (personas.isNotEmpty()) {
                    val applied = personas.firstOrNull { it.id == appliedPersonaId }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .uiCard(shape = RoundedCornerShape(UIRadiusCard), elevation = 6.dp)
                            .clickable { pickingPersona = true }
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = applied?.name ?: personaToggleLabel,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = UIFriendBarTitleColor
                            )
                            if (applied != null) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = applied.role,
                                    fontSize = 12.sp,
                                    color = UIFriendBarItemMetaColor
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = if (applied == null) "选择 ›" else "换一个 ›",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = UIFriendBarTagTextBlue
                        )
                    }
                }

                LabeledInput(
                    label = "昵称",
                    value = name,
                    onValueChange = { name = it },
                    placeholder = "例如：小谋",
                    singleLine = true
                )

                LabeledInput(
                    label = "角色",
                    value = role,
                    onValueChange = { role = it },
                    placeholder = "例如：产品策略顾问",
                    singleLine = true
                )

                LabeledInput(
                    label = "角色设定（可选）",
                    value = prompt,
                    onValueChange = { prompt = it },
                    placeholder = "人设背景、说话风格或行为规范",
                    minLines = 4
                )

                SectionLabel(text = "模型与能力")
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .uiCard(shape = RoundedCornerShape(UIRadiusCard), elevation = 6.dp)
                ) {
                    // 模型配置入口（点击弹层选择厂商和模型）
                    if (providers.isEmpty() && !editing) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenSettings)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "暂无可用模型服务",
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = UIFriendBarTitleColor
                                )
                                Text(
                                    text = "需先配置至少一个服务商 Key",
                                    fontSize = 12.sp,
                                    color = UIFriendBarItemMetaColor
                                )
                            }
                            Text(
                                text = "去设置 ›",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = UIFriendBarCreateButtonText
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (providers.isEmpty()) onOpenSettings() else pickingModel = true
                                }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "对话模型",
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = UIFriendBarTitleColor
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = if (selectedBrand.isNotBlank() && selectedModel.isNotBlank()) {
                                        "$selectedBrand · $selectedModel"
                                    } else {
                                        selectedModel.ifBlank { "点击选择厂商与模型" }
                                    },
                                    fontSize = 12.sp,
                                    color = UIFriendBarItemMetaColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (providers.isEmpty()) "去设置 ›" else "选择 ›",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = UIFriendBarTagTextBlue
                            )
                        }
                    }

                    if (thinkingSwitchable) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .height(0.75.dp)
                                .background(UISeparator)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "深度思考",
                                modifier = Modifier.weight(1f),
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = UIFriendBarTitleColor
                            )
                            Switch(
                                checked = thinking,
                                onCheckedChange = { thinking = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = UIFriendBarTagTextBlue,
                                    uncheckedThumbColor = Color.White,
                                    uncheckedTrackColor = UIChatSendDisabled,
                                    uncheckedBorderColor = Color.Transparent
                                )
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .height(0.75.dp)
                            .background(UISeparator)
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { pickingVoice = true }
                            .padding(start = 16.dp, end = 12.dp, top = 11.dp, bottom = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "朗读音色",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = UIFriendBarTitleColor
                            )
                            Spacer(Modifier.height(2.dp))
                            val serviceLabel = TTSServiceCatalog.all
                                .firstOrNull { it.id == ttsConfigId }?.label
                                ?: TTSServiceCatalog.all.firstOrNull()?.label.orEmpty()
                            val voiceDisplay = if (voiceBuiltIn) {
                                VoiceCatalog.labelOf(ttsConfigId, voiceId)
                            } else {
                                "自定义：$voiceId"
                            }
                            Text(
                                text = if (serviceLabel.isNotBlank()) "$serviceLabel · $voiceDisplay" else voiceDisplay,
                                fontSize = 12.sp,
                                color = UIFriendBarItemMetaColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        UIVoicePreviewButton(
                            playing = isPreviewingVoice && previewingVoiceId == voiceId,
                            onClick = { onPreviewVoice(ttsConfigId, voiceId) }
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "更换 ›",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = UIFriendBarTagTextBlue
                        )
                    }
                    if (previewError != null) {
                        Text(
                            text = previewError,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = UIFriendBarRed
                        )
                    }
                    if (live2dSkins.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .height(0.75.dp)
                                .background(UISeparator)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { pickingSkin = true }
                                .padding(start = 16.dp, end = 12.dp, top = 11.dp, bottom = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "内置皮套",
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = UIFriendBarTitleColor
                                )
                                Spacer(Modifier.height(2.dp))
                                val skinLabel = Live2DSkinCatalog.displayLabel(
                                    skins = live2dSkins,
                                    friendSkinId = live2dSkinId,
                                    defaultSkinId = defaultLive2dSkinId
                                )
                                Text(
                                    text = "$skinLabel（共 ${live2dSkins.size} 款内置可选）",
                                    fontSize = 12.sp,
                                    color = UIFriendBarItemMetaColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "更换 ›",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = UIFriendBarTagTextBlue
                            )
                        }
                    }
                }
            }

            // 底部按钮栏同样不用通栏白条：和页面里其他卡片一样浮起来，
            // 靠圆角 + 描边 + 投影和内容分开，而不是一条直角白带贴边。
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .uiCard(shape = RoundedCornerShape(UIRadiusCard), elevation = 12.dp)
                    .pageInsetsBottom()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .shadow(
                            elevation = if (canSubmit) 8.dp else 0.dp,
                            shape = RoundedCornerShape(UIRadiusControl),
                            clip = false,
                            ambientColor = UIBlobBlue,
                            spotColor = UIBlobBlue
                        )
                        .clip(RoundedCornerShape(UIRadiusControl))
                        .then(
                            if (canSubmit) {
                                Modifier.background(UIActionBrush)
                            } else {
                                Modifier.background(UIChatSendDisabled)
                            }
                        )
                        .clickable(enabled = canSubmit) {
                            onSubmit(name, role, prompt, avatarBytes, thinking, voiceId, ttsConfigId, live2dSkinId)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = submitLabel,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (canSubmit) Color.White else UIFriendBarSubtitleColor
                    )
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
                avatarBytes = bytes
                cropUri = null
            }
        )
    }

    if (pickingModel) {
        UIModelPickerSheet(
            providers = providers,
            selectedBrand = selectedBrand,
            onBrandSelect = onBrandSelect,
            models = models,
            selectedModel = selectedModel,
            isLoadingModels = isLoadingModels,
            onModelSelect = { picked ->
                onModelSelect(picked)
                pickingModel = false
            },
            isGateway = isGateway,
            modelGroups = modelGroups,
            priceIsSnapshot = priceIsSnapshot,
            priceSnapshotDate = priceSnapshotDate,
            canRefreshPrice = canRefreshPrice,
            isRefreshingPrice = isRefreshingPrice,
            onRefreshPrice = onRefreshPrice,
            editing = editing,
            onDismiss = { pickingModel = false },
        )
    }

    if (pickingVoice) {
        UIVoicePickerSheet(
            providerId = ttsConfigId,
            currentVoiceId = voiceId,
            isPreviewing = isPreviewingVoice,
            previewingVoiceId = previewingVoiceId,
            previewError = previewError,
            onDismiss = { pickingVoice = false },
            onPick = { picked ->
                // 选中即收起：这一步只是挑声音，没有别的要填
                voiceId = picked
                pickingVoice = false
            },
            onPreview = { picked -> onPreviewVoice(ttsConfigId, picked) },
            onProviderChange = { newId ->
                if (ttsConfigId != newId) {
                    ttsConfigId = newId
                    voiceId = null
                    onClearPreviewError()
                }
            }
        )
    }

    if (pickingSkin) {
        UILive2DSkinPickerSheet(
            skins = live2dSkins,
            currentSkinId = live2dSkinId,
            defaultSkinId = defaultLive2dSkinId,
            onDismiss = { pickingSkin = false },
            onPick = { picked ->
                live2dSkinId = picked
                pickingSkin = false
            }
        )
    }

    if (pickingBatch) {
        UIBatchCreateSheet(
            providers = batchProviders,
            readyTts = batchTts,
            personas = personas,
            onDismiss = { pickingBatch = false },
            onCreate = { count, categories, brands, ttsIds, assignVoice, allowPaid ->
                val created = onCreateBatch(
                    count, categories, brands, ttsIds, assignVoice, allowPaid
                )
                if (created > 0) {
                    // 建完就离开这个表单：留在原地下次会重复创建一遍
                    onCancel()
                }
                created
            }
        )
    }

    if (pickingPersona) {
        UIPersonaPickerSheet(
            personas = personas,
            onDismiss = { pickingPersona = false },
            onPick = { persona ->
                pickingPersona = false
                val unchanged = name == persona.name && role == persona.role && prompt == persona.prompt
                if (unchanged || (name.isBlank() && role.isBlank() && prompt.isBlank())) {
                    name = persona.name
                    role = persona.role
                    prompt = persona.prompt
                    appliedPersonaId = persona.id
                } else {
                    pendingPersona = persona
                }
            }
        )
    }

    val replacing = pendingPersona
    if (replacing != null) {
        UIIosDialog(
            title = "替换现在的内容？",
            subtitle = "套用「${replacing.name}」会覆盖已经填好的昵称、角色和设定。",
            onDismiss = { pendingPersona = null },
            actions = {
                UIDialogButtons(
                    confirmText = "替换",
                    onConfirm = {
                        name = replacing.name
                        role = replacing.role
                        prompt = replacing.prompt
                        appliedPersonaId = replacing.id
                        pendingPersona = null
                    },
                    cancelText = "再想想",
                    onCancel = { pendingPersona = null }
                )
            }
        )
    }
}

@Composable
private fun UIModelPickerSheet(
    providers: List<UIProvider>,
    selectedBrand: String,
    onBrandSelect: (String) -> Unit,
    models: List<String>,
    selectedModel: String,
    isLoadingModels: Boolean,
    onModelSelect: (String) -> Unit,
    isGateway: Boolean,
    modelGroups: List<UIModelGroup>,
    priceIsSnapshot: Boolean,
    priceSnapshotDate: String?,
    canRefreshPrice: Boolean,
    isRefreshingPrice: Boolean,
    onRefreshPrice: () -> Unit,
    editing: Boolean,
    onDismiss: () -> Unit,
) {
    val official = providers.filterNot { it.isGateway }
    val gateways = providers.filter { it.isGateway }
    val selectedProvider = providers.firstOrNull { it.brand == selectedBrand }

    UISheetDialog(
        title = "选择对话模型",
        onDismiss = onDismiss,
        maxHeight = 640.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (official.isNotEmpty()) {
                SectionLabel(text = "官方厂商")
                ProviderGrid(
                    providers = official,
                    selectedBrand = selectedBrand,
                    onBrandSelect = onBrandSelect
                )
            }
            if (gateways.isNotEmpty()) {
                SectionLabel(text = "聚合与自定义")
                ProviderGrid(
                    providers = gateways,
                    selectedBrand = selectedBrand,
                    onBrandSelect = onBrandSelect
                )
            }

            SectionLabel(text = "可用模型")
            if (isLoadingModels) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = UIFriendBarTagTextBlue
                    )
                    Text(
                        text = "正在获取模型列表…",
                        fontSize = 13.sp,
                        color = UIFriendBarItemMetaColor
                    )
                }
            }

            val modelInList = selectedModel in models ||
                modelGroups.any { group -> group.models.any { it.id == selectedModel } }
            if (editing && !isLoadingModels && selectedModel.isNotBlank() && !modelInList && selectedProvider != null) {
                ModelOption(
                    model = UIModelOption(id = selectedModel, label = "$selectedModel（当前使用）"),
                    selected = true,
                    onClick = onDismiss
                )
            }

            if (modelGroups.isNotEmpty()) {
                ModelGroupBrowser(
                    groups = modelGroups,
                    selectedModel = selectedModel,
                    onModelSelect = onModelSelect,
                    canRefreshPrice = canRefreshPrice,
                    isRefreshingPrice = isRefreshingPrice,
                    onRefreshPrice = onRefreshPrice
                )
            } else {
                models.forEach { model ->
                    ModelOption(
                        model = UIModelOption(id = model, label = model),
                        selected = model == selectedModel,
                        onClick = { onModelSelect(model) }
                    )
                }
            }

            val hasAnyPrice = modelGroups.any { group -> group.models.any { it.price != null } }
            if (hasAnyPrice) {
                PriceFootnote(
                    isSnapshot = priceIsSnapshot,
                    capturedAt = priceSnapshotDate
                )
            } else if (!isGateway && selectedProvider != null) {
                Text(
                    text = "由 ${selectedProvider.company} 提供",
                    fontSize = 11.5.sp,
                    color = UIFriendBarItemMetaColor
                )
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun ProviderGrid(
    providers: List<UIProvider>,
    selectedBrand: String,
    onBrandSelect: (String) -> Unit
) {
    providers.chunked(2).forEach { rowProviders ->
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            rowProviders.forEach { provider ->
                ProviderChip(
                    provider = provider,
                    selected = provider.brand == selectedBrand,
                    onClick = { onBrandSelect(provider.brand) },
                    modifier = Modifier.weight(1f)
                )
            }
            if (rowProviders.size == 1) {
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ProviderChip(
    provider: UIProvider,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .uiControl(
                shape = RoundedCornerShape(UIRadiusControl),
                color = if (selected) UIFriendBarTagBgBlue else UIGlassSurfaceStrong
            )
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 11.dp)
    ) {
        Text(
            text = provider.brand,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) UIFriendBarTagTextBlue else UIFriendBarTitleColor
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = provider.company,
            fontSize = 11.sp,
            color = UIFriendBarItemMetaColor
        )
    }
}

/**
 * 聚合平台的模型浏览区：厂商横向滑动，选中厂商的模型竖向列出。
 *
 * 之前是每个厂商一整段竖着堆，硅基流动十几家品牌加起来几十屏，
 * 想找「Qwen」得一路滑到底。改成标签栏之后，横向翻牌子、竖向看模型，
 * 两个方向各管一件事，找起来快很多。
 */
@Composable
private fun ModelGroupBrowser(
    groups: List<UIModelGroup>,
    selectedModel: String,
    onModelSelect: (String) -> Unit,
    canRefreshPrice: Boolean = false,
    isRefreshingPrice: Boolean = false,
    onRefreshPrice: () -> Unit = {}
) {
    // 默认落在第一个分组（也就是「全部」）：不确定选哪家时，先看全局最实用
    var selectedVendor by rememberSaveable { mutableStateOf(groups.firstOrNull()?.vendor) }
    // 换厂商后旧的分组可能已经不存在了，回落到第一个；空列表直接不画
    val current = groups.firstOrNull { it.vendor == selectedVendor } ?: groups.firstOrNull() ?: return

    // 「全部」里可以切换升序 / 降序；切到具体厂商时保留状态，
    // 但那边本来就只有一种顺序，不显示这个开关
    var ascending by rememberSaveable { mutableStateOf(true) }
    val models = remember(current, ascending) {
        if (current.isAll && !ascending) {
            current.models.sortedWith(
                compareBy<UIModelOption> { it.sortWeight == null }
                    .thenByDescending { it.sortWeight ?: 0.0 }
                    .thenBy { it.id.lowercase() }
            )
        } else {
            current.models
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 2.dp)
        ) {
            items(groups, key = { it.vendor }) { group ->
                ModelVendorChip(
                    group = group,
                    selected = group.vendor == current.vendor,
                    onClick = { selectedVendor = group.vendor }
                )
            }
        }

        Row(
            modifier = Modifier.padding(start = 4.dp, top = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "共 ${models.size} 个",
                fontSize = 11.sp,
                color = UIFriendBarItemMetaColor.copy(alpha = 0.7f)
            )
            val from = current.from
            if (from != null) {
                Spacer(Modifier.width(6.dp))
                Text(
                    // 「免费」后面再加「起」不通，所以免费时不加
                    text = if (from == "免费") from else "$from 起",
                    fontSize = 11.sp,
                    color = UIFriendBarItemMetaColor
                )
            }
            Spacer(Modifier.weight(1f))
            if (current.isAll) {
                PriceOrderToggle(ascending = ascending, onToggle = { ascending = !ascending })
            }
            // 只有价目从网页抓的平台才给刷新按钮，OpenRouter 的价格跟着模型列表一起回来
            if (canRefreshPrice) {
                Spacer(Modifier.width(8.dp))
                PriceRefreshButton(
                    refreshing = isRefreshingPrice,
                    onClick = onRefreshPrice
                )
            }
        }

        models.forEach { model ->
            ModelOption(
                model = model,
                selected = model.id == selectedModel,
                onClick = { onModelSelect(model.id) },
                // 「全部」里混着各家厂商，不标来源就分不清两个同名模型
                showVendor = current.isAll
            )
        }
    }
}

/** 厂商标签：名字 + 起价，选中时染成品牌蓝。 */
@Composable
private fun ModelVendorChip(
    group: UIModelGroup,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .uiControl(
                shape = RoundedCornerShape(50),
                color = if (selected) UIFriendBarTagBgBlue else UIGlassSurfaceStrong
            )
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = group.vendor,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) UIFriendBarTagTextBlue else UIFriendBarTitleColor
        )
        Text(
            text = " ${group.models.size}",
            fontSize = 10.sp,
            color = UIFriendBarItemMetaColor.copy(alpha = 0.75f)
        )
    }
}

/** 「价格升序 / 降序」的小开关，只在「全部」里出现。 */
@Composable
private fun PriceOrderToggle(ascending: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .uiControl(
                shape = RoundedCornerShape(50),
                color = UIFriendBarTagBgBlue.copy(alpha = 0.7f)
            )
            .clickable { onToggle() }
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (ascending) "价格从低到高" else "价格从高到低",
            fontSize = 11.sp,
            color = UIFriendBarTagTextBlue
        )
        Spacer(Modifier.width(3.dp))
        Text(
            text = if (ascending) "↑" else "↓",
            fontSize = 11.sp,
            color = UIFriendBarTagTextBlue
        )
    }
}

/**
 * 手动刷新价格的小按钮。
 *
 * 聚合平台的价格是从定价页抓的，可能都过去一天了，用户想核实时不用
 * 专门跑一趟设置页。刷新期间转圈并禁用，避免连点发出多次请求。
 */
@Composable
private fun PriceRefreshButton(refreshing: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .uiControl(
                shape = RoundedCornerShape(50),
                color = UIGlassSurfaceStrong
            )
            .clickable(enabled = !refreshing) { onClick() }
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (refreshing) {
            CircularProgressIndicator(
                modifier = Modifier.size(10.dp),
                strokeWidth = 1.5.dp,
                color = UIFriendBarTagTextBlue
            )
            Spacer(Modifier.width(5.dp))
            Text(text = "刷新中", fontSize = 11.sp, color = UIFriendBarTagTextBlue)
        } else {
            Text(text = "刷新价格", fontSize = 11.sp, color = UIFriendBarTagTextBlue)
        }
    }
}

@Composable
private fun ModelOption(
    model: UIModelOption,
    selected: Boolean,
    onClick: () -> Unit,
    /** 跨厂商列表里补一行来源厂商。 */
    showVendor: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(UIRadiusControl))
            .background(if (selected) UIFriendBarTagBgBlue else UIGlassSurfaceStrong)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick,
            colors = RadioButtonDefaults.colors(selectedColor = UIFriendBarTagTextBlue)
        )
        Spacer(Modifier.width(4.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = model.label,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                color = UIFriendBarTitleColor
            )
            // 「全部」里同名模型不止一个，跟一行小字说明出处
            val vendorName = model.vendorName
            if (showVendor && vendorName != null) {
                Text(
                    text = vendorName,
                    fontSize = 10.sp,
                    color = UIFriendBarItemMetaColor.copy(alpha = 0.8f)
                )
            }
            val price = model.price
            if (price != null) {
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = price,
                        fontSize = 11.sp,
                        color = priceToneColor(model.tone)
                    )
                    // 分档模型标一句「分段计价」，否则用户会以为这就是全部价格
                    if (model.bands.isNotEmpty()) {
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "分段计价",
                            fontSize = 10.sp,
                            color = UIFriendBarItemMetaColor.copy(alpha = 0.8f)
                        )
                    }
                }
                // 贵的那几档用小字排在下面，不抢主价的视线
                model.bands.forEach { band ->
                    Spacer(Modifier.height(1.dp))
                    Text(
                        text = band,
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        color = UIFriendBarItemMetaColor.copy(alpha = 0.85f)
                    )
                }
            }
        }
    }
}

/**
 * 价格说明。
 *
 * 快照价格必须标注来源日期：一句话能避免用户拿三个月前的价去对账单。
 */
@Composable
private fun PriceFootnote(
    isSnapshot: Boolean,
    capturedAt: String?
) {
    Column(modifier = Modifier.padding(start = 4.dp, top = 2.dp)) {
        Text(
            text = "价格按每百万 token 计（输入 / 输出），便宜的排在前面",
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = UIFriendBarItemMetaColor
        )
        if (isSnapshot && capturedAt != null) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = "该平台接口不返回价格，此处取自 $capturedAt 的定价页，实际以平台账单为准",
                fontSize = 11.sp,
                lineHeight = 15.sp,
                color = UIFriendBarItemMetaColor.copy(alpha = 0.75f)
            )
        }
    }
}

/** 按价格档位给文字上色，不用比数字也能看出便宜还是贵。 */
@Composable
private fun priceToneColor(tone: UIPriceTone?): Color = when (tone) {
    UIPriceTone.CHEAP -> UIAtelierJade
    UIPriceTone.NORMAL -> UIFriendBarItemMetaColor
    UIPriceTone.EXPENSIVE -> UIAtelierBrass
    null -> UIFriendBarItemMetaColor
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(start = 4.dp),
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        color = UIFriendBarItemMetaColor
    )
}

@Composable
private fun LabeledInput(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    singleLine: Boolean = false,
    minLines: Int = 1
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SectionLabel(text = label)
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .uiControl(
                    shape = RoundedCornerShape(UIRadiusControl),
                    color = UIGlassSurfaceStrong
                )
                .padding(horizontal = 15.dp, vertical = 13.dp)
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    fontSize = 15.sp,
                    color = UIFriendBarItemMetaColor.copy(alpha = 0.75f)
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.fillMaxWidth(),
                textStyle = TextStyle(fontSize = 15.sp, color = UIFriendBarTitleColor),
                singleLine = singleLine,
                minLines = minLines,
                maxLines = if (singleLine) 1 else 8,
                cursorBrush = SolidColor(UIFriendBarTagTextBlue),
                keyboardOptions = KeyboardOptions(
                    imeAction = if (singleLine) ImeAction.Next else ImeAction.Default
                )
            )
        }
    }
}
