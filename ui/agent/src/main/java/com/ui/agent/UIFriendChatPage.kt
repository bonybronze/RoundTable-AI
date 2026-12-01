package com.ui.agent

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.core.ai.model.ChatMessage
import com.core.ai.model.Live2DSkin
import com.core.ai.model.Live2DSkinCatalog
import com.core.ai.model.TokenUsage
import com.core.common.emotion.EmotionDetector
import com.ui.agent.live2d.computeHeadBubbleStackPlacement
import com.ui.agent.live2d.Live2DActionDetector
import com.ui.agent.live2d.tailThoughtSnippet
import com.ui.common.UIAvatar
import com.ui.common.UIMarkdownText
import com.ui.common.pageInsets
import com.ui.common.pageInsetsBottom
import com.ui.common.stableInsets
import com.ui.common.theme.UIActionBrush
import com.ui.common.theme.UIAtelierSand
import com.ui.common.theme.UIBlobBlue
import com.ui.common.theme.UIBubbleUserBrush
import com.ui.common.theme.UIChatErrorBg
import com.ui.common.theme.UIChatSendDisabled
import com.ui.common.theme.UIComposerHeight
import com.ui.common.theme.UIFriendBarItemMetaColor
import com.ui.common.theme.UIFriendBarRed
import com.ui.common.theme.UIFriendBarTagBgBlue
import com.ui.common.theme.UIFriendBarTagTextBlue
import com.ui.common.theme.UIFriendBarTitleColor
import com.ui.common.theme.UIGlassStroke
import com.ui.common.theme.UIGlassSurfaceStrong
import com.ui.common.theme.UIGradientBackground
import com.ui.common.theme.UIIsDarkTheme
import com.ui.common.theme.UIRadiusBubble
import com.ui.common.theme.UIRadiusBubbleTail
import com.ui.common.theme.UIRadiusCard
import com.ui.common.theme.UIRadiusControl
import com.ui.common.theme.UIShadowSoft
import com.ui.common.theme.uiCard
import com.ui.common.theme.uiControl
import com.ui.common.theme.uiHairlineBottom
import kotlinx.coroutines.delay

/**
 * 聊天顶栏里模型标签的宽度上限。
 *
 * 顶栏比列表项更挤：返回键 + 头像 + 名字 + 角色 + 标签挤在同一行，
 * 而标签是「补充信息」，名字才是主体。120dp 够放
 * `DeepSeek-V3.1-Terminus` 这种真实 id 的主要部分，再多就把角色名挤没了。
 */
private val CHAT_TAG_MAX_WIDTH = 92.dp

@Composable
private fun stageHaloBrush(): Brush {
    val center = if (UIIsDarkTheme) {
        Color(0xFF7B9EFF).copy(alpha = 0.16f)
    } else {
        Color.White.copy(alpha = 0.34f)
    }
    val mid = if (UIIsDarkTheme) {
        Color(0xFF9F7BFF).copy(alpha = 0.05f)
    } else {
        Color.White.copy(alpha = 0.08f)
    }
    return Brush.radialGradient(colors = listOf(center, mid, Color.Transparent))
}

@Composable
fun UIFriendChatPage(
    friendName: String,
    role: String,
    model: String,
    avatarPath: String?,
    userAvatarPath: String?,
    messages: List<ChatMessage>,
    input: String,
    isSending: Boolean,
    /**
     * 正在流式接收的回复。它不在 [messages] 里——还没落库的临时消息不该混进历史，
     * 否则「重试」和上下文裁剪都会把它当成一次完整回答。
     */
    streaming: ChatMessage?,
    error: String?,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onAvatarClick: () -> Unit,
    live2dEnabled: Boolean = true,
    onToggleLive2d: (Boolean) -> Unit = {},
    live2dSkinId: String? = null,
    live2dSkins: List<Live2DSkin> = emptyList(),
    defaultLive2dSkinId: String? = null,
    onSelectLive2dSkin: (String?) -> Unit = {},
    onSetDefaultLive2dSkin: ((String) -> Unit)? = null
) {
    val liveThinking = streaming?.reasoning.orEmpty()
    val streamingReply = streaming?.content.orEmpty()
    val lastThinking = remember(messages) {
        messages.lastOrNull { it.role == ChatMessage.ASSISTANT }?.reasoning.orEmpty()
    }

    // 情绪优先从正在流式输出的正文或最近一条 AI 回复推断。
    val emotion = remember(messages, streamingReply) {
        val sample = streamingReply.takeIf { it.isNotBlank() }
            ?: messages.lastOrNull { it.role == ChatMessage.ASSISTANT }?.content
        EmotionDetector.detect(sample)
    }

    // 口型驱动：流式出字时实时张合；非流式返回时在消息落地瞬间补一小段说话动画。
    var sawStreamingReply by remember { mutableStateOf(false) }
    var fallbackSpeakPulse by remember { mutableStateOf(false) }
    LaunchedEffect(isSending, streamingReply.isNotEmpty()) {
        if (isSending && streamingReply.isNotEmpty()) {
            sawStreamingReply = true
        } else if (!isSending) {
            sawStreamingReply = false
        }
    }
    LaunchedEffect(messages.size) {
        val last = messages.lastOrNull()
        if (live2dEnabled && !isSending && last?.role == ChatMessage.ASSISTANT && !sawStreamingReply) {
            fallbackSpeakPulse = true
            delay((last.content.length * 40L).coerceIn(1100L, 2200L))
            fallbackSpeakPulse = false
        }
    }
    val speaking = live2dEnabled && (streamingReply.isNotBlank() || fallbackSpeakPulse)

    var headAnchor by remember { mutableStateOf(Live2DHeadAnchor()) }
    var showThoughtDialog by remember { mutableStateOf(false) }
    var pickingSkin by remember { mutableStateOf(false) }
    val resolvedSkin = remember(live2dSkins, live2dSkinId, defaultLive2dSkinId) {
        Live2DSkinCatalog.resolve(live2dSkins, live2dSkinId, defaultLive2dSkinId)
    }
    var recallDismissed by remember { mutableStateOf(false) }
    LaunchedEffect(isSending, lastThinking) {
        if (isSending || lastThinking.isNotBlank()) {
            recallDismissed = false
        }
    }

    val isThinkingPhase = isSending && streamingReply.isEmpty()
    val latestAssistantMessage = remember(messages) {
        messages.lastOrNull { it.role == ChatMessage.ASSISTANT }
    }
    val live2dAction = if (isThinkingPhase) Live2DAction.THINKING else
        Live2DActionDetector.detect(streamingReply.ifBlank { latestAssistantMessage?.content }, speaking)
    val headReplyMessage: ChatMessage? = when {
        isSending && streamingReply.isNotBlank() -> streaming
        isSending -> null
        else -> latestAssistantMessage
    }
    val fullThought = when {
        liveThinking.isNotBlank() -> liveThinking
        !isSending && lastThinking.isNotBlank() -> lastThinking
        else -> ""
    }
    val showThoughtItem = isThinkingPhase || (!isSending && lastThinking.isNotBlank() && !recallDismissed)
    val showHeadStack = live2dEnabled && (showThoughtItem || headReplyMessage != null)

    UIGradientBackground(modifier = Modifier.fillMaxSize()) {
        if (live2dEnabled) {
            // 虚拟形象分屏模式：顶栏 + 上 2/3 半身舞台（头顶向上冒泡：思考 + 最新 AI 回复） + 下 1/3 透明历史区
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .stableInsets()
            ) {
                ChatTopBar(
                    friendName = friendName,
                    role = role,
                    model = model,
                    avatarPath = avatarPath,
                    onBack = onBack,
                    onAvatarClick = onAvatarClick,
                    live2dOn = true,
                    showSkinButton = live2dSkins.isNotEmpty(),
                    onOpenSkinPicker = { pickingSkin = true },
                    onToggleLive2D = { onToggleLive2d(false) }
                )

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    val bodyHeight = maxHeight

                    // 背景固定层：上 2/3 半身 Live2D，下 1/3 留空给透明历史区，键盘弹出不压扁立绘
                    Column(modifier = Modifier.fillMaxSize()) {
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(2f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(stageHaloBrush())
                            )
                            UILive2DView(
                                modifier = Modifier.fillMaxSize(),
                                emotion = emotion,
                                speaking = speaking,
                                action = live2dAction,
                                framing = Live2DFraming.HALF_BODY,
                                modelPath = resolvedSkin?.modelPath,
                                onHeadAnchor = { headAnchor = it }
                            )
                            androidx.compose.animation.AnimatedVisibility(
                                visible = showHeadStack,
                                modifier = Modifier.fillMaxSize(),
                                enter = fadeIn(tween(180)) + scaleIn(tween(200), initialScale = 0.88f),
                                exit = fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.92f)
                            ) {
                                HeadBubbleStack(
                                    stageWidthPx = constraints.maxWidth,
                                    stageHeightPx = constraints.maxHeight,
                                    headAnchor = headAnchor,
                                    isActivelyThinking = isThinkingPhase,
                                    showThoughtItem = showThoughtItem,
                                    thoughtSnippet = tailThoughtSnippet(liveThinking),
                                    hasExpandableThought = fullThought.isNotBlank(),
                                    replyContent = headReplyMessage?.content.orEmpty(),
                                    isStreamingReply = isSending && streamingReply.isNotBlank(),
                                    onExpandThought = {
                                        if (fullThought.isNotBlank()) showThoughtDialog = true
                                    },
                                    onDismissThoughtRecall = { recallDismissed = true }
                                )
                            }
                        }
                        Spacer(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                    }

                    // 下三分之一透明历史区 + 输入框：底部 1/3 保留完整历史记录可滚动查看
                    val density = LocalDensity.current
                    val imeExtraDp = with(density) {
                        (WindowInsets.ime.getBottom(this) - WindowInsets.systemBars.getBottom(this))
                            .coerceAtLeast(0)
                            .toDp()
                    }
                    val restingDockHeight = bodyHeight / 3f
                    val dockHeight = restingDockHeight
                        .coerceAtMost((bodyHeight - imeExtraDp - 72.dp).coerceAtLeast(156.dp))

                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .pageInsetsBottom()
                            .height(dockHeight)
                    ) {
                        DialogueDockCard(
                            friendName = friendName,
                            role = role,
                            avatarPath = avatarPath,
                            userAvatarPath = userAvatarPath,
                            messages = messages,
                            input = input,
                            isSending = isSending,
                            // 思考气泡与实时回复已在人物头顶上方展现，底部历史列表专注承接历史记录，避免重复堆叠
                            streamingForTimeline = null,
                            typingLabel = "",
                            error = error,
                            onInputChange = onInputChange,
                            onSend = onSend,
                            onStop = onStop,
                            onRetry = onRetry
                        )
                    }
                }
            }
        } else {
            // 经典全屏聊天模式（关闭 Live2D 时保持 dev 的完整聊天视图）
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .pageInsets()
            ) {
                ChatTopBar(
                    friendName = friendName,
                    role = role,
                    model = model,
                    avatarPath = avatarPath,
                    onBack = onBack,
                    onAvatarClick = onAvatarClick,
                    live2dOn = false,
                    showSkinButton = live2dSkins.isNotEmpty(),
                    onOpenSkinPicker = { pickingSkin = true },
                    onToggleLive2D = { onToggleLive2d(true) }
                )

                MessageTimeline(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    friendName = friendName,
                    role = role,
                    avatarPath = avatarPath,
                    userAvatarPath = userAvatarPath,
                    messages = messages,
                    isSending = isSending,
                    streaming = streaming,
                    typingLabel = "$friendName 正在输入…",
                    error = error,
                    onRetry = onRetry,
                    compactMode = false
                )

                ChatInputBar(
                    input = input,
                    isSending = isSending,
                    onInputChange = onInputChange,
                    onSend = onSend,
                    onStop = onStop
                )
            }
        }
    }

    if (showThoughtDialog && fullThought.isNotBlank()) {
        AlertDialog(
            onDismissRequest = { showThoughtDialog = false },
            title = {
                Text(
                    text = "$friendName 的思考过程",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = UIFriendBarTitleColor
                )
            },
            text = {
                Text(
                    text = fullThought,
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = UIFriendBarTitleColor.copy(alpha = 0.85f)
                )
            },
            confirmButton = {
                TextButton(onClick = { showThoughtDialog = false }) {
                    Text("收起")
                }
            }
        )
    }

    if (pickingSkin && live2dSkins.isNotEmpty()) {
        UILive2DSkinPickerSheet(
            skins = live2dSkins,
            currentSkinId = live2dSkinId,
            defaultSkinId = defaultLive2dSkinId,
            onDismiss = { pickingSkin = false },
            onPick = { picked ->
                onSelectLive2dSkin(picked)
                if (!live2dEnabled) onToggleLive2d(true)
                pickingSkin = false
            },
            onSetDefault = onSetDefaultLive2dSkin
        )
    }
}

/**
 * 固定在 Live2D 舞台底部的 1/3 对话区，无整块底色背景，直接透出全局背景渐变。
 */
@Composable
private fun DialogueDockCard(
    friendName: String,
    role: String,
    avatarPath: String?,
    userAvatarPath: String?,
    messages: List<ChatMessage>,
    input: String,
    isSending: Boolean,
    streamingForTimeline: ChatMessage?,
    typingLabel: String,
    error: String?,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onRetry: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        MessageTimeline(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.12f to Color.Black,
                            0.94f to Color.Black,
                            1.0f to Color.Black.copy(alpha = 0.35f)
                        ),
                        blendMode = BlendMode.DstIn
                    )
                },
            friendName = friendName,
            role = role,
            avatarPath = avatarPath,
            userAvatarPath = userAvatarPath,
            messages = messages,
            isSending = false,
            streaming = streamingForTimeline,
            typingLabel = typingLabel,
            error = error,
            onRetry = onRetry,
            compactMode = true
        )

        ChatInputBar(
            input = input,
            isSending = isSending,
            onInputChange = onInputChange,
            onSend = onSend,
            onStop = onStop
        )
    }
}

/**
 * 锚定在 Live2D 脑袋正上方的气泡栈：思考气泡与最新 AI 回复从发冠上方起步、向上生长，绝不遮挡人物脑袋。
 */
@Composable
private fun HeadBubbleStack(
    stageWidthPx: Int,
    stageHeightPx: Int,
    headAnchor: Live2DHeadAnchor,
    isActivelyThinking: Boolean,
    showThoughtItem: Boolean,
    thoughtSnippet: String,
    hasExpandableThought: Boolean,
    replyContent: String,
    isStreamingReply: Boolean,
    onExpandThought: () -> Unit,
    onDismissThoughtRecall: () -> Unit
) {
    val density = LocalDensity.current
    val marginPx = with(density) { 12.dp.roundToPx() }
    val topMarginPx = with(density) { 26.dp.roundToPx() }
    val gapAboveCrownPx = with(density) { 24.dp.roundToPx() }
    val defaultStackWidthPx = with(density) { 196.dp.roundToPx() }
    val defaultStackHeightPx = with(density) { 56.dp.roundToPx() }

    var stackSize by remember { mutableStateOf(IntSize.Zero) }
    val placement = remember(
        stageWidthPx,
        stageHeightPx,
        headAnchor,
        stackSize,
        marginPx,
        topMarginPx,
        gapAboveCrownPx
    ) {
        computeHeadBubbleStackPlacement(
            stageWidthPx = stageWidthPx,
            stageHeightPx = stageHeightPx,
            headAnchor = headAnchor,
            stackWidthPx = if (stackSize.width > 0) stackSize.width else defaultStackWidthPx,
            stackHeightPx = if (stackSize.height > 0) stackSize.height else defaultStackHeightPx,
            marginPx = marginPx,
            gapAboveCrownPx = gapAboveCrownPx,
            topMarginPx = topMarginPx
        )
    }

    val animatedStackOffset by animateIntOffsetAsState(
        targetValue = IntOffset(placement.stackX, placement.stackY),
        animationSpec = spring(stiffness = 380f),
        label = "head_bubble_stack_pos"
    )
    val maxSkyDp = with(density) { placement.maxHeightPx.toDp() }
    val medRadiusPx = with(density) { 4.dp.roundToPx() }
    val smlRadiusPx = with(density) { 2.5.dp.roundToPx() }

    val pulse = rememberInfiniteTransition(label = "thought_dots")
    val dotPhase by pulse.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "dot_phase"
    )

    Box(modifier = Modifier.fillMaxSize()) {
        // 指向头冠的两个小引导圆点（位于气泡底边与发冠之间的安全间隙内）
        Box(
            modifier = Modifier
                .offset {
                    IntOffset(
                        placement.smallDotX - smlRadiusPx,
                        placement.smallDotY - smlRadiusPx
                    )
                }
                .size(5.dp)
                .shadow(2.dp, CircleShape, clip = false, ambientColor = UIShadowSoft, spotColor = UIShadowSoft)
                .clip(CircleShape)
                .background(UIGlassSurfaceStrong)
                .border(0.6.dp, UIGlassStroke, CircleShape)
        )
        Box(
            modifier = Modifier
                .offset {
                    IntOffset(
                        placement.mediumDotX - medRadiusPx,
                        placement.mediumDotY - medRadiusPx
                    )
                }
                .size(8.dp)
                .shadow(3.dp, CircleShape, clip = false, ambientColor = UIShadowSoft, spotColor = UIShadowSoft)
                .clip(CircleShape)
                .background(UIGlassSurfaceStrong)
                .border(0.6.dp, UIGlassStroke, CircleShape)
        )

        Column(
            modifier = Modifier
                .offset { animatedStackOffset }
                .onSizeChanged { stackSize = it }
                .heightIn(max = maxSkyDp)
                .widthIn(min = 104.dp, max = 216.dp),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.Bottom)
        ) {
            if (showThoughtItem) {
                val cloudShape = RoundedCornerShape(16.dp)
                Column(
                    modifier = Modifier
                        .widthIn(min = 92.dp, max = 220.dp)
                        .shadow(
                            elevation = 8.dp,
                            shape = cloudShape,
                            clip = false,
                            ambientColor = UIShadowSoft,
                            spotColor = UIShadowSoft
                        )
                        .clip(cloudShape)
                        .background(UIGlassSurfaceStrong)
                        .border(0.6.dp, UIGlassStroke, cloudShape)
                        .then(
                            if (hasExpandableThought) {
                                Modifier.clickable(onClick = onExpandThought)
                            } else {
                                Modifier
                            }
                        )
                        .padding(horizontal = 11.dp, vertical = 6.dp)
                ) {
                    if (isActivelyThinking) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "思考中",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = UIFriendBarTagTextBlue
                            )
                            Spacer(Modifier.width(4.dp))
                            repeat(3) { index ->
                                val active = ((dotPhase - index + 3f) % 3f) < 1.2f
                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = 1.5.dp)
                                        .size(4.dp)
                                        .alpha(if (active) 1f else 0.28f)
                                        .clip(CircleShape)
                                        .background(UIFriendBarTagTextBlue)
                                )
                            }
                        }
                        if (thoughtSnippet.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = thoughtSnippet,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                color = UIFriendBarTitleColor.copy(alpha = 0.82f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "思考过程",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = UIFriendBarTagTextBlue
                            )
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "收起思考气泡",
                                tint = UIFriendBarItemMetaColor,
                                modifier = Modifier
                                    .size(13.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onDismissThoughtRecall)
                            )
                        }
                    }
                }
            }

            if (replyContent.isNotBlank()) {
                val replyScrollState = rememberScrollState()
                LaunchedEffect(replyContent.length, isStreamingReply) {
                    if (isStreamingReply) {
                        replyScrollState.scrollTo(replyScrollState.maxValue)
                    }
                }
                val speechShape = RoundedCornerShape(18.dp)
                Box(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .shadow(
                            elevation = 8.dp,
                            shape = speechShape,
                            clip = false,
                            ambientColor = UIShadowSoft,
                            spotColor = UIShadowSoft
                        )
                        .clip(speechShape)
                        .background(UIGlassSurfaceStrong)
                        .border(0.75.dp, UIGlassStroke, speechShape)
                        .padding(horizontal = 13.dp, vertical = 10.dp)
                        .verticalScroll(replyScrollState)
                ) {
                    val availableLines = ((maxSkyDp.value - (if (showThoughtItem) 40f else 0f) - 24f) / 19f)
                        .toInt()
                        .coerceIn(2, 4)
                    UIMarkdownText(
                        text = replyContent,
                        color = UIFriendBarTitleColor,
                        baseSize = 13.5.sp,
                        baseLineHeight = 19.sp,
                        trailing = if (isStreamingReply) "▌" else "",
                        maxLines = if (isStreamingReply) Int.MAX_VALUE else availableLines,
                        overflow = if (isStreamingReply) TextOverflow.Clip else TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun MessageTimeline(
    modifier: Modifier,
    friendName: String,
    role: String,
    avatarPath: String?,
    userAvatarPath: String?,
    messages: List<ChatMessage>,
    isSending: Boolean,
    streaming: ChatMessage?,
    typingLabel: String,
    error: String?,
    onRetry: () -> Unit,
    compactMode: Boolean
) {
    val listState = rememberLazyListState()
    val streamingLength = streaming?.content?.length ?: 0
    val showTyping = streaming == null && isSending
    val totalItems = messages.size +
        (if (streaming != null || showTyping) 1 else 0) +
        (if (error != null) 1 else 0)
    var didInitialScroll by remember { mutableStateOf(false) }
    var listHeight by remember { mutableIntStateOf(0) }

    LaunchedEffect(messages.size, isSending, error, streamingLength) {
        if (totalItems <= 0) return@LaunchedEffect
        val target = totalItems - 1
        when {
            !didInitialScroll -> {
                listState.scrollToItem(target)
                didInitialScroll = true
            }
            streamingLength > 0 -> listState.scrollToItem(target)
            else -> listState.animateScrollToItem(target)
        }
    }

    LaunchedEffect(listHeight) {
        if (listHeight > 0 && totalItems > 0) {
            listState.scrollToItem(totalItems - 1)
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.onSizeChanged { listHeight = it.height },
        contentPadding = PaddingValues(
            start = if (compactMode) 12.dp else 16.dp,
            end = if (compactMode) 12.dp else 16.dp,
            top = if (compactMode) 18.dp else 16.dp,
            bottom = if (compactMode) 10.dp else 16.dp
        ),
        verticalArrangement = Arrangement.spacedBy(if (compactMode) 10.dp else 12.dp)
    ) {
        if (messages.isEmpty() && streaming == null && !showTyping) {
            item {
                if (compactMode) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "和「$friendName」聊聊吧",
                            textAlign = TextAlign.Center,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = UIFriendBarTitleColor
                        )
                        if (role.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = role,
                                textAlign = TextAlign.Center,
                                fontSize = 12.sp,
                                color = UIFriendBarItemMetaColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 36.dp, start = 12.dp, end = 12.dp)
                            .uiCard(shape = RoundedCornerShape(UIRadiusCard), elevation = 2.dp)
                            .padding(horizontal = 22.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        UIAvatar(
                            name = friendName,
                            avatarPath = avatarPath,
                            size = 62.dp,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.border(1.dp, UIGlassStroke, RoundedCornerShape(18.dp))
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "和「$friendName」聊聊吧",
                            textAlign = TextAlign.Center,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = UIFriendBarTitleColor
                        )
                        if (role.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = role,
                                textAlign = TextAlign.Center,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                                color = UIFriendBarItemMetaColor
                            )
                        }
                    }
                }
            }
        }
        items(messages.size, key = { idx -> "msg_$idx" }) { idx ->
            val message = messages[idx]
            MessageBubble(
                message = message,
                friendName = friendName,
                avatarPath = avatarPath,
                userAvatarPath = userAvatarPath
            )
        }
        if (streaming != null) {
            item(key = "streaming_bubble") {
                MessageBubble(
                    message = streaming,
                    friendName = friendName,
                    avatarPath = avatarPath,
                    userAvatarPath = userAvatarPath,
                    streaming = true
                )
            }
        } else if (showTyping) {
            item(key = "typing_indicator") { TypingIndicator(typingLabel) }
        }
        if (error != null) {
            item(key = "error_banner") { ErrorBanner(message = error, onRetry = onRetry) }
        }
    }
}

@Composable
private fun ChatTopBar(
    friendName: String,
    role: String,
    model: String,
    avatarPath: String?,
    onBack: () -> Unit,
    onAvatarClick: () -> Unit,
    live2dOn: Boolean,
    showSkinButton: Boolean = false,
    onOpenSkinPicker: () -> Unit = {},
    onToggleLive2D: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .uiHairlineBottom()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .uiControl(shape = RoundedCornerShape(10.dp), color = UIGlassSurfaceStrong)
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "返回",
                tint = UIFriendBarTitleColor,
                modifier = Modifier.size(17.dp)
            )
        }
        Spacer(Modifier.width(8.dp))
        UIAvatar(
            name = friendName,
            avatarPath = avatarPath,
            size = 34.dp,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .border(1.dp, UIGlassStroke, RoundedCornerShape(10.dp))
                .clickable { onAvatarClick() }
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = friendName,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold,
                color = UIFriendBarTitleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (role.isNotBlank()) {
                Text(
                    text = role,
                    fontSize = 11.sp,
                    color = UIFriendBarItemMetaColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        val tag = shortModelTag(model)
        if (tag.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .widthIn(max = CHAT_TAG_MAX_WIDTH)
                    .clip(RoundedCornerShape(8.dp))
                    .background(UIFriendBarTagBgBlue)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = tag,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = UIFriendBarTagTextBlue,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (showSkinButton) {
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .uiControl(
                        shape = RoundedCornerShape(10.dp),
                        color = UIGlassSurfaceStrong
                    )
                    .clickable(onClick = onOpenSkinPicker),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Checkroom,
                    contentDescription = "更换内置皮套",
                    tint = UIFriendBarTitleColor,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .size(34.dp)
                .uiControl(
                    shape = RoundedCornerShape(10.dp),
                    color = if (live2dOn) UIFriendBarTagBgBlue else UIGlassSurfaceStrong
                )
                .clickable(onClick = onToggleLive2D),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (live2dOn) Icons.Filled.Person else Icons.Outlined.Person,
                contentDescription = if (live2dOn) "关闭立绘" else "显示立绘",
                tint = if (live2dOn) UIFriendBarTagTextBlue else UIFriendBarItemMetaColor,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

@Composable
private fun MessageBubble(
    message: ChatMessage,
    friendName: String,
    avatarPath: String?,
    userAvatarPath: String?,
    streaming: Boolean = false
) {
    val isUser = message.role == ChatMessage.USER
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top
    ) {
        if (!isUser) {
            UIAvatar(
                name = friendName,
                avatarPath = avatarPath,
                size = 34.dp,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.border(1.dp, UIGlassStroke, RoundedCornerShape(10.dp))
            )
            Spacer(Modifier.width(8.dp))
        }
        val bubbleShape = RoundedCornerShape(
            topStart = UIRadiusBubble,
            topEnd = UIRadiusBubble,
            bottomEnd = if (isUser) UIRadiusBubbleTail else UIRadiusBubble,
            bottomStart = if (isUser) UIRadiusBubble else UIRadiusBubbleTail
        )
        Box(
            modifier = Modifier
                .widthIn(max = 280.dp)
                .shadow(
                    elevation = if (isUser) 4.dp else 2.dp,
                    shape = bubbleShape,
                    clip = false,
                    ambientColor = UIShadowSoft,
                    spotColor = UIShadowSoft
                )
                .clip(bubbleShape)
                .then(
                    if (isUser) {
                        Modifier.background(UIBubbleUserBrush)
                    } else {
                        Modifier
                            .background(UIGlassSurfaceStrong)
                            .border(1.dp, UIGlassStroke, bubbleShape)
                    }
                )
                .padding(horizontal = 14.dp, vertical = 11.dp)
        ) {
            Column {
                message.reasoning?.takeIf { it.isNotBlank() }?.let { reasoning ->
                    ReasoningBlock(
                        reasoning = reasoning,
                        expandedByDefault = streaming && message.content.isBlank(),
                        thinking = streaming && message.content.isBlank(),
                        usage = message.usage,
                    )
                    if (message.content.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                    }
                }
                if (message.content.isNotBlank() || !streaming) {
                    if (isUser) {
                        Text(
                            text = message.content,
                            fontSize = 15.sp,
                            lineHeight = 22.sp,
                            color = Color(0xFFFFFBF4)
                        )
                    } else {
                        UIMarkdownText(
                            text = message.content,
                            color = UIFriendBarTitleColor,
                            baseSize = 15.sp,
                            baseLineHeight = 22.sp,
                            trailing = if (streaming) "▌" else ""
                        )
                    }
                } else if (message.reasoning.isNullOrBlank()) {
                    Text(
                        text = "…",
                        fontSize = 15.sp,
                        color = UIFriendBarItemMetaColor
                    )
                }
            }
        }
        if (isUser) {
            Spacer(Modifier.width(8.dp))
            UIAvatar(
                name = "我",
                avatarPath = userAvatarPath,
                size = 34.dp,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.border(1.dp, UIGlassStroke, RoundedCornerShape(10.dp))
            )
        }
    }
}

@Composable
private fun ReasoningBlock(
    reasoning: String,
    expandedByDefault: Boolean,
    thinking: Boolean,
    usage: TokenUsage? = null,
) {
    var expanded by remember { mutableStateOf(expandedByDefault) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(UIAtelierSand.copy(alpha = 0.65f))
            .border(0.75.dp, UIGlassStroke, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 3.dp, height = 11.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(UIFriendBarTagTextBlue)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (thinking) "正在思考…" else "思考过程",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = UIFriendBarItemMetaColor
            )
            Spacer(Modifier.weight(1f))
            if (usage != null && usage.total > 0) {
                Text(
                    text = TokenUsage.format(usage),
                    fontSize = 10.sp,
                    color = UIFriendBarTagTextBlue
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = if (expanded) "收起" else "展开",
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                color = UIFriendBarTagTextBlue
            )
        }
        if (expanded) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = reasoning,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = UIFriendBarItemMetaColor
            )
        }
    }
}

@Composable
private fun TypingIndicator(label: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start
    ) {
        Row(
            modifier = Modifier
                .uiControl(shape = RoundedCornerShape(50), color = UIGlassSurfaceStrong)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(12.dp),
                strokeWidth = 1.5.dp,
                color = UIFriendBarTagTextBlue
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                fontSize = 12.5.sp,
                color = UIFriendBarItemMetaColor
            )
        }
    }
}

@Composable
private fun ErrorBanner(message: String, onRetry: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(UIRadiusControl))
            .background(UIChatErrorBg)
            .border(0.5.dp, UIFriendBarRed.copy(alpha = 0.12f), RoundedCornerShape(UIRadiusControl))
            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = message,
            modifier = Modifier.weight(1f),
            fontSize = 13.sp,
            color = UIFriendBarRed
        )
        TextButton(onClick = onRetry) {
            Text(
                text = "重试",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = UIFriendBarRed
            )
        }
    }
}

@Composable
private fun ChatInputBar(
    input: String,
    isSending: Boolean,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit
) {
    val canSend = input.isNotBlank() && !isSending
    val showStop = isSending
    val buttonEnabled = showStop || canSend

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .uiCard(
                shape = RoundedCornerShape(UIRadiusCard),
                color = UIGlassSurfaceStrong,
                elevation = 5.dp
            )
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(UIAtelierSand.copy(alpha = 0.72f))
                .border(0.8.dp, UIGlassStroke, RoundedCornerShape(14.dp))
                .heightIn(min = UIComposerHeight)
                .padding(horizontal = 14.dp, vertical = 9.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (input.isEmpty()) {
                Text(
                    text = "说点什么…",
                    fontSize = 15.sp,
                    color = UIFriendBarItemMetaColor
                )
            }
            BasicTextField(
                value = input,
                onValueChange = onInputChange,
                modifier = Modifier.fillMaxWidth(),
                textStyle = TextStyle(fontSize = 15.sp, color = UIFriendBarTitleColor),
                maxLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (canSend) onSend() })
            )
        }
        Spacer(Modifier.width(8.dp))
        val btnShape = RoundedCornerShape(14.dp)
        Box(
            modifier = Modifier
                .size(UIComposerHeight)
                .shadow(
                    elevation = if (buttonEnabled) 6.dp else 0.dp,
                    shape = btnShape,
                    clip = false,
                    ambientColor = UIBlobBlue,
                    spotColor = UIBlobBlue
                )
                .clip(btnShape)
                .then(
                    when {
                        showStop -> Modifier.background(UIFriendBarRed)
                        canSend -> Modifier.background(UIActionBrush)
                        else -> Modifier.background(UIChatSendDisabled.copy(alpha = 0.65f))
                    }
                )
                .clickable(enabled = buttonEnabled) { if (showStop) onStop() else onSend() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (showStop) Icons.Filled.Stop else Icons.AutoMirrored.Filled.Send,
                contentDescription = if (showStop) "停止生成" else "发送",
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
