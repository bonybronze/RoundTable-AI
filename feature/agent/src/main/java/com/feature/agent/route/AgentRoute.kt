package com.feature.agent.route

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.core.persona.PersonaCatalog
import com.core.ai.model.Live2DSkinCatalog
import com.core.ai.model.ModelPrices
import com.core.ai.model.VoiceCatalog
import com.core.repository.settings.AIProviderCatalog
import com.feature.agent.contract.AgentScreen
import com.feature.agent.contract.AgentUiState
import com.feature.agent.data.toUIModelGroups
import com.feature.agent.model.Provider
import com.feature.agent.vm.AgentViewModel
import com.ui.agent.UIFriendChatPage
import com.ui.agent.UIFriendCreateScreen
import com.ui.agent.UIFriendInfoScreen
import com.ui.agent.data.UIProvider

@Composable
fun AgentRoute(
    initial: AgentScreen,
    onExit: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: AgentViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsState()
    var screen by remember(initial) { mutableStateOf(initial) }

    LaunchedEffect(Unit) {
        if (state.loaded) viewModel.refresh()
    }

    DisposableEffect(Unit) {
        onDispose { viewModel.stopVoicePreview() }
    }

    LaunchedEffect(screen) {
        val current = screen
        if (current is AgentScreen.Chat) {
            viewModel.openChat(current.friendId)
        }
    }

    BackHandler {
        // 系统返回要按「来路」退，不能一律退出到底：
        // 信息页是从聊天页进来的，退回聊天页才符合预期。
        val back = when (val current = screen) {
            is AgentScreen.Info -> AgentScreen.Chat(current.friendId)
            is AgentScreen.Edit -> AgentScreen.Chat(current.friendId)
            else -> null
        }
        if (back != null) screen = back else onExit()
    }

    when (val current = screen) {
        AgentScreen.Create -> {
            LaunchedEffect(Unit) {
                viewModel.prepareCreate()
            }
            // 只含配了 Key 的厂商：批量创建也只能在这些里面随机
            val uiProviders = state.providers.toUIProviders()
            UIFriendCreateScreen(
                providers = uiProviders,
                selectedBrand = state.selectedBrand,
                onBrandSelect = viewModel::selectBrand,
                models = state.models,
                selectedModel = state.selectedModel,
                isLoadingModels = state.isLoadingModels,
                onModelSelect = viewModel::selectModel,
                initialThinking = state.thinkingEnabled,
                onCancel = onExit,
                personas = PersonaCatalog.all,
                isGateway = state.isGateway,
                modelGroups = state.gatewayModels.toUIModelGroups(state.priceCurrency),
                priceIsSnapshot = state.priceIsSnapshot,
                priceSnapshotDate = state.priceSnapshotDate,
                canRefreshPrice = canRefreshGatewayPrice(state),
                isRefreshingPrice = state.isRefreshingPrice,
                onRefreshPrice = viewModel::refreshPrice,
                onPreviewVoice = viewModel::previewVoice,
                isPreviewingVoice = state.previewingVoice,
                previewingVoiceId = state.previewingVoiceId,
                previewError = state.previewError,
                onClearPreviewError = viewModel::clearVoicePreviewError,
                batchProviders = uiProviders,
                batchTts = state.readyTts,
                onCreateBatch = { count, categories, brands, ttsIds, assignVoice, allowPaid ->
                    // 分类在路由层就摊平成模板列表：ViewModel 不依赖模板目录的结构，
                    // 以后换成「收藏的模板」「最近用过」也不用改 VM
                    viewModel.createFriendsBatch(
                        personas = PersonaCatalog.all.filter { it.category in categories },
                        count = count,
                        brands = brands,
                        ttsIds = if (assignVoice) ttsIds else emptySet(),
                        allowPaid = allowPaid
                    )
                },
                live2dSkins = state.live2dSkins,
                defaultLive2dSkinId = state.defaultLive2dSkinId,
                onOpenSettings = onOpenSettings,
                onSubmit = { name, role, prompt, avatarBytes, thinking, voiceId, ttsConfigId, live2dSkinId ->
                    val friend = viewModel.createFriend(
                        name = name,
                        role = role,
                        prompt = prompt,
                        avatarBytes = avatarBytes,
                        thinkingEnabled = thinking,
                        voiceId = voiceId,
                        ttsConfigId = ttsConfigId,
                        live2dSkinId = live2dSkinId
                    )
                    if (friend != null) {
                        screen = AgentScreen.Chat(friend.id)
                    }
                }
            )
        }

        is AgentScreen.Chat -> {
            val friend = state.activeFriend
            if (!state.loaded) {
                // 等好友列表加载完成，避免刚进入就被误判为「好友已删除」
            } else if (friend == null) {
                LaunchedEffect(Unit) { onExit() }
            } else {
                UIFriendChatPage(
                    friendName = friend.name,
                    role = friend.role,
                    model = friend.model,
                    avatarPath = friend.avatarPath,
                    userAvatarPath = state.userAvatarPath,
                    messages = friend.messages,
                    input = state.input,
                    isSending = state.isSending,
                    streaming = state.streaming,
                    error = state.error,
                    live2dEnabled = state.live2dEnabled,
                    onToggleLive2d = viewModel::setLive2dEnabled,
                    live2dSkinId = friend.live2dSkinId,
                    live2dSkins = state.live2dSkins,
                    defaultLive2dSkinId = state.defaultLive2dSkinId,
                    onSelectLive2dSkin = { skinId ->
                        viewModel.setFriendLive2dSkin(friend.id, skinId)
                    },
                    onSetDefaultLive2dSkin = { skinId ->
                        viewModel.setDefaultLive2dSkin(skinId)
                    },
                    onInputChange = viewModel::updateInput,
                    onSend = viewModel::send,
                    onStop = viewModel::stopReply,
                    onBack = onExit,
                    onRetry = viewModel::retry,
                    // 点头像先去信息页，不再直接弹相册：
                    // 用户多半只是想看看这个角色的设定和模型，
                    // 直接跳相册显得突兀，还得先取消才能继续。
                    onAvatarClick = { screen = AgentScreen.Info(friend.id) }
                )
            }
        }

        is AgentScreen.Info -> {
            // 信息页总是从聊天页进来，activeFriendId 那时已经设好；
            // 先按 id 查列表，查不到再退回 activeFriend 兜底。
            val friend = state.friends.firstOrNull { it.id == current.friendId }
                ?: state.activeFriend?.takeIf { it.id == current.friendId }
            if (!state.loaded) {
                // 等好友列表加载完成
            } else if (friend == null) {
                // 好友被删了，退回聊天（聊天那条分支会再检测并退出）
                LaunchedEffect(Unit) { screen = AgentScreen.Chat(current.friendId) }
            } else {
                // 进详情页就查一次额度：余额见底、套餐窗口用光、方舟上的模型没开通，
                // 这些只有在这一页才看得见，而它们直接决定「这个好友还能不能聊」。
                LaunchedEffect(friend.id, friend.brand, friend.model) {
                    viewModel.loadBalance(friend.brand, friend.model)
                }
                UIFriendInfoScreen(
                    friendName = friend.name,
                    role = friend.role,
                    model = friend.model,
                    brand = friend.brand,
                    company = friend.company,
                    prompt = friend.prompt,
                    thinkingEnabled = friend.thinkingEnabled,
                    messageCount = friend.messages.size,
                    avatarPath = friend.avatarPath,
                    balance = state.balance,
                    onBack = { screen = AgentScreen.Chat(friend.id) },
                    onChangeAvatar = { bytes -> viewModel.setFriendAvatar(friend.id, bytes) },
                    onRefreshBalance = { viewModel.loadBalance(friend.brand, friend.model) },
                    onEdit = { screen = AgentScreen.Edit(friend.id) },
                    voiceLabel = VoiceCatalog.labelOf(friend.ttsConfigId, friend.voiceId),
                    live2dSkinLabel = Live2DSkinCatalog.displayLabel(
                        skins = state.live2dSkins,
                        friendSkinId = friend.live2dSkinId,
                        defaultSkinId = state.defaultLive2dSkinId
                    ),
                )
            }
        }

        is AgentScreen.Edit -> {
            val friend = state.friends.firstOrNull { it.id == current.friendId }
            if (!state.loaded) {
                // 等好友列表加载完成
            } else if (friend == null) {
                LaunchedEffect(Unit) { onExit() }
            } else {
                LaunchedEffect(friend.id) {
                    viewModel.prepareEdit(friend.brand, friend.model)
                }
                val returnFromEdit = {
                    if (initial is AgentScreen.Edit) {
                        onExit()
                    } else {
                        screen = AgentScreen.Info(friend.id)
                    }
                }
                val selectedBrand = state.selectedBrand.ifBlank { friend.brand }
                val selectedModel = state.selectedModel.ifBlank { friend.model }
                UIFriendCreateScreen(
                    providers = state.providers.toUIProviders(),
                    selectedBrand = selectedBrand,
                    onBrandSelect = viewModel::selectBrand,
                    models = state.models,
                    selectedModel = selectedModel,
                    isLoadingModels = state.isLoadingModels,
                    onModelSelect = viewModel::selectModel,
                    onCancel = returnFromEdit,
                    onSubmit = { name, role, prompt, avatarBytes, thinking, voiceId, ttsConfigId, live2dSkinId ->
                        viewModel.saveFriendEdits(
                            friendId = friend.id,
                            name = name,
                            role = role,
                            prompt = prompt,
                            avatarBytes = avatarBytes,
                            thinkingEnabled = thinking,
                            voiceId = voiceId,
                            ttsConfigId = ttsConfigId,
                            brand = selectedBrand,
                            model = selectedModel,
                            live2dSkinId = live2dSkinId
                        )
                        returnFromEdit()
                    },
                    title = "编辑 AI 好友",
                    submitLabel = "保存",
                    initialName = friend.name,
                    initialRole = friend.role,
                    initialPrompt = friend.prompt,
                    initialAvatarPath = friend.avatarPath,
                    initialThinking = friend.thinkingEnabled,
                    initialVoiceId = friend.voiceId,
                    initialTtsConfigId = friend.ttsConfigId,
                    initialLive2dSkinId = friend.live2dSkinId,
                    live2dSkins = state.live2dSkins,
                    defaultLive2dSkinId = state.defaultLive2dSkinId,
                    editing = true,
                    modelLabel = "${friend.brand} · ${friend.model}",
                    personas = PersonaCatalog.all,
                    personaToggleLabel = "换成内置模板",
                    isGateway = state.isGateway,
                    modelGroups = state.gatewayModels.toUIModelGroups(state.priceCurrency),
                    priceIsSnapshot = state.priceIsSnapshot,
                    priceSnapshotDate = state.priceSnapshotDate,
                    canRefreshPrice = canRefreshGatewayPrice(state),
                    isRefreshingPrice = state.isRefreshingPrice,
                    onRefreshPrice = viewModel::refreshPrice,
                    onPreviewVoice = viewModel::previewVoice,
                    isPreviewingVoice = state.previewingVoice,
                    previewingVoiceId = state.previewingVoiceId,
                    previewError = state.previewError,
                    onClearPreviewError = viewModel::clearVoicePreviewError,
                    onOpenSettings = onOpenSettings
                )
            }
        }
    }
}

private fun List<Provider>.toUIProviders(): List<UIProvider> = map {
    UIProvider(
        brand = it.brand,
        company = it.company,
        thinkingSwitchable = it.thinkingSwitchable,
        isGateway = it.isGateway
    )
}

/** 只有能抓定价页的聚合平台才显示刷新价格按钮（例如硅基流动；OpenRouter 随列表自带报价）。 */
private fun canRefreshGatewayPrice(state: AgentUiState): Boolean =
    state.isGateway && state.selectedProvider?.let { provider ->
        AIProviderCatalog.all.firstOrNull { it.name == provider.brand }
            ?.let { ModelPrices.canRefresh(it.id) } == true
    } == true
