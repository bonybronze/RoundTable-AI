package com.ui.clocktower.data

import androidx.compose.ui.graphics.Color
import com.ui.common.table.UITableTokens
import java.text.Collator
import java.util.Locale

enum class UIClocktowerApiState { UNCHECKED, CHECKING, OK, FAILED }

enum class UIClocktowerFriendSort(val label: String) {
    VENDOR("按厂商"),
    API_STATUS("连通优先"),
    SELECTED_FIRST("已选优先"),
    MODEL("按模型"),
    NAME("按名称"),
    DEFAULT("默认"),
}

private fun UIClocktowerApiState.sortRank(): Int = when (this) {
    UIClocktowerApiState.OK -> 0
    UIClocktowerApiState.CHECKING -> 1
    UIClocktowerApiState.UNCHECKED -> 2
    UIClocktowerApiState.FAILED -> 3
}

private fun UIClocktowerFriend.effectiveVendor(): String =
    vendor.trim()
        .ifBlank { modelLabel.substringBefore("·").trim() }
        .ifBlank { "其他" }

/**
 * 按厂商分组并排序（好友人数多的厂商组排前面，同数量按厂商名拼音排序；组内按连通状态与名称排序）。
 */
fun groupClocktowerFriendsByVendor(
    friends: List<UIClocktowerFriend>,
): List<Pair<String, List<UIClocktowerFriend>>> {
    if (friends.isEmpty()) return emptyList()
    val collator = Collator.getInstance(Locale.CHINA)
    val inGroupComparator = compareBy<UIClocktowerFriend> { it.checkState.sortRank() }
        .then { a, b ->
            val cmp = collator.compare(a.name, b.name)
            if (cmp != 0) cmp else a.name.compareTo(b.name, ignoreCase = true)
        }
    return friends
        .groupBy { it.effectiveVendor() }
        .entries
        .map { (vendorName, list) -> vendorName to list.sortedWith(inGroupComparator) }
        .sortedWith { a, b ->
            val sizeCmp = b.second.size.compareTo(a.second.size)
            if (sizeCmp != 0) sizeCmp else collator.compare(a.first, b.first)
        }
}

/**
 * 对「选人」列表的好友按指定方式排序，同时保证同优先级按中文拼音/名称与原始顺序稳定输出。
 */
fun sortClocktowerFriends(
    friends: List<UIClocktowerFriend>,
    selectedIds: List<String>,
    sort: UIClocktowerFriendSort,
): List<UIClocktowerFriend> {
    if (friends.size <= 1 || sort == UIClocktowerFriendSort.DEFAULT) return friends
    val collator = Collator.getInstance(Locale.CHINA)
    val nameComparator = Comparator<UIClocktowerFriend> { a, b ->
        val cmp = collator.compare(a.name, b.name)
        if (cmp != 0) cmp else a.name.compareTo(b.name, ignoreCase = true)
    }
    return when (sort) {
        UIClocktowerFriendSort.DEFAULT -> friends
        UIClocktowerFriendSort.VENDOR -> groupClocktowerFriendsByVendor(friends).flatMap { it.second }
        UIClocktowerFriendSort.API_STATUS -> friends.sortedWith(
            compareBy<UIClocktowerFriend> { it.checkState.sortRank() }.then(nameComparator),
        )
        UIClocktowerFriendSort.SELECTED_FIRST -> {
            val selectedOrder = selectedIds.withIndex().associate { it.value to it.index }
            friends.sortedWith { a, b ->
                val idxA = selectedOrder[a.id]
                val idxB = selectedOrder[b.id]
                when {
                    idxA != null && idxB != null -> idxA.compareTo(idxB)
                    idxA != null -> -1
                    idxB != null -> 1
                    else -> {
                        val rankCmp = a.checkState.sortRank().compareTo(b.checkState.sortRank())
                        if (rankCmp != 0) rankCmp else nameComparator.compare(a, b)
                    }
                }
            }
        }
        UIClocktowerFriendSort.MODEL -> friends.sortedWith(
            Comparator<UIClocktowerFriend> { a, b ->
                val modelCmp = collator.compare(a.modelLabel, b.modelLabel)
                if (modelCmp != 0) return@Comparator modelCmp
                val rankCmp = a.checkState.sortRank().compareTo(b.checkState.sortRank())
                if (rankCmp != 0) rankCmp else nameComparator.compare(a, b)
            },
        )
        UIClocktowerFriendSort.NAME -> friends.sortedWith(
            nameComparator.thenBy { it.checkState.sortRank() },
        )
    }
}

data class UIClocktowerFriend(
    val id: String,
    val name: String,
    val role: String,
    val modelLabel: String,
    val vendor: String = "",
    val avatarPath: String? = null,
    val checkState: UIClocktowerApiState = UIClocktowerApiState.UNCHECKED,
    val checkMessage: String? = null,
)

data class UIClocktowerRecord(
    val id: String,
    val updatedAtText: String,
    val finished: Boolean,
    val day: Int,
    val phaseLabel: String,
    val winnerLabel: String?,
    val playerCount: Int,
    val withHuman: Boolean,
)

data class UIClocktowerOption(
    val key: String,
    val label: String,
    val hint: String,
    val requiresStoryteller: Boolean = false,
)

data class UIClocktowerScriptOption(
    val key: String,
    val name: String,
    val badge: String,
    val tagline: String,
    val roleCount: Int,
    val requiresStoryteller: Boolean = false,
    val storytellerRequiredRoleNames: List<String> = emptyList(),
)

enum class UIClocktowerTeam { UNKNOWN, TOWNSFOLK, OUTSIDER, MINION, DEMON }

enum class UIClocktowerTimeOfDay { DAY, DUSK, NIGHT }

enum class UIClocktowerParticipationMode { PLAYER, STORYTELLER, SPECTATE }

data class UIClocktowerManualDeal(
    val rolesByFriendId: Map<String, String> = emptyMap(),
    val drunkApparentRoleKey: String? = null,
    val lunaticApparentRoleKey: String? = null,
    val redHerringSeat: Int? = null,
    val goodTwinSeat: Int? = null,
    val grandmotherChildSeat: Int? = null,
)

data class UIClocktowerManualCheck(
    val valid: Boolean,
    val summary: String,
    val error: String? = null,
)

data class UIClocktowerSeat(
    val seat: Int,
    val name: String,
    val avatarPath: String? = null,
    val modelLabel: String = "",
    val skinModelPath: String? = null,
    val alive: Boolean,
    val isHuman: Boolean,
    val isSpeaking: Boolean = false,
    val whisperPartnerSeat: Int? = null,
    val ghostVoteAvailable: Boolean = false,
    val poisoned: Boolean = false,
    val drunk: Boolean = false,
    val isRedHerring: Boolean = false,
    val isProtected: Boolean = false,
    val isExecutionProtected: Boolean = false,
    val witchCursed: Boolean = false,
    val madRoleLabel: String? = null,
    val isPseudoDead: Boolean = false,
    val isEvilConverted: Boolean = false,
    val isGrandmotherChild: Boolean = false,
    val isGoodTwin: Boolean = false,
    val butlerMasterSeat: Int? = null,
    val vigormortisRetained: Boolean = false,
    val usedAbilityLabel: String? = null,
    val isOnTheBlock: Boolean = false,
    val isKnownEvilMate: Boolean = false,
    val apparentRoleLabel: String = "",
    val trueRoleLabel: String = "",
    val roleAbilityLabel: String = "",
    val team: UIClocktowerTeam = UIClocktowerTeam.UNKNOWN,
) {
    fun statusFlagLabels(isReview: Boolean = false): List<String> = buildList {
        if (!alive) {
            when {
                isPseudoDead -> add("假死中")
                !isReview -> add(if (ghostVoteAvailable) "亡·有幽灵票" else "亡·幽灵票已用")
                ghostVoteAvailable -> add("余幽灵票")
            }
        }
        if (isOnTheBlock && !isReview) add("处决台")
        if (poisoned) add(if (isReview) "曾中毒" else "中毒")
        if (drunk) add(if (isReview) "曾醉酒" else "醉酒")
        if (isRedHerring) add("天敌干扰")
        if (isProtected && !isReview) add("受保护")
        if (isExecutionProtected && !isReview) add("处决免死")
        if (witchCursed && !isReview) add("女巫诅咒")
        if (!madRoleLabel.isNullOrBlank() && !isReview) add("疯狂:$madRoleLabel")
        if (isEvilConverted) add("转邪")
        if (isGrandmotherChild) add("祖母孙子")
        if (isGoodTwin) add("善良双子")
        if (butlerMasterSeat != null) add("主人:${butlerMasterSeat}号")
        if (vigormortisRetained) add("亡骨留能")
        if (!usedAbilityLabel.isNullOrBlank()) add(usedAbilityLabel)
    }
}

enum class UIClocktowerBubbleKind { STORYTELLER, SPEECH, WHISPER, NOMINATION, VOTE, SECRET }

data class UIClocktowerBubble(
    val id: String,
    val day: Int,
    val seat: Int?,
    val speakerName: String?,
    val speakerAvatar: String? = null,
    val kind: UIClocktowerBubbleKind,
    val scopeTag: String = "",
    val text: String,
    val reasoning: String = "",
    val tokenText: String = "",
)

data class UIClocktowerLiveBubble(
    val seat: Int,
    val speakerName: String,
    val speakerAvatar: String? = null,
    val content: String,
    val reasoning: String = "",
    val isDecision: Boolean = false,
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
    val estimatedTokens: Boolean = false,
)

data class UIClocktowerRetryPrompt(
    val seat: Int,
    val message: String,
    val attempt: Int,
)

data class UIClocktowerWaiting(
    val key: String,
    val seat: Int?,
    val speakerName: String?,
    val speakerAvatar: String? = null,
    val actionLabel: String,
    val maskedNight: Boolean = false,
    val done: Int,
    val total: Int,
    val pendingSeats: List<Int> = emptyList(),
    val limitSeconds: Int = 0,
)

sealed interface UIClocktowerHumanAction {
    data class PickTarget(
        val title: String,
        val subtitle: String,
        val allowPass: Boolean,
        val passLabel: String = "跳过 / 不选",
        val targets: List<UIClocktowerSeat>,
        val isStorytellerPick: Boolean = false,
        val alertBanner: String? = null,
    ) : UIClocktowerHumanAction

    data class PickPair(
        val title: String,
        val targets: List<UIClocktowerSeat>,
    ) : UIClocktowerHumanAction

    data class Speak(
        val title: String,
        val hint: String,
        val endRoomLabel: String? = null,
        val endRoomValue: String? = null,
    ) : UIClocktowerHumanAction

    data class WhisperInviteConfirm(
        val inviterSeat: Int,
        val inviterName: String,
        val promptTitle: String? = null,
        val promptBody: String? = null,
        val acceptLabel: String = "同意进入私聊",
        val declineLabel: String = "婉拒私聊",
    ) : UIClocktowerHumanAction

    data class ClockwiseVote(
        val nominatorSeat: Int,
        val nomineeSeat: Int,
        val yesSoFar: Int,
        val requiredVotes: Int,
        val isGhostVote: Boolean,
        val mustAbstainByButler: Boolean,
    ) : UIClocktowerHumanAction

    data class StorytellerInfo(
        val seat: Int,
        val targetName: String,
        val targetAvatarPath: String? = null,
        val roleTitle: String,
        val teamLabel: String,
        val abilitySummary: String,
        val statusSummary: String,
        val isHealthyAndSober: Boolean,
        val contextSummary: String,
        val suggestedInfo: String,
        val team: UIClocktowerTeam,
        val alertBanner: String? = null,
    ) : UIClocktowerHumanAction
}

data class UIClocktowerWhisperPair(
    val seatA: Int,
    val nameA: String,
    val avatarA: String? = null,
    val seatB: Int,
    val nameB: String,
    val avatarB: String? = null,
    val canSeeContent: Boolean,
)

data class UIClocktowerScriptRole(
    val key: String,
    val name: String,
    val enName: String,
    val team: UIClocktowerTeam,
    val abilitySummary: String,
    val firstNightOrder: Int? = null,
    val otherNightOrder: Int? = null,
    val inGameSeats: List<Int> = emptyList(),
    val isDrunkDisguise: Boolean = false,
    val isDemonBluff: Boolean = false,
    val requiresStoryteller: Boolean = false,
) {
    val isInPlay: Boolean get() = inGameSeats.isNotEmpty()
}

enum class ClocktowerReviewRoleScope {
    ALL,
    IN_PLAY,
    OUT_OF_PLAY,
}

fun filterClocktowerReviewRoles(
    roles: List<UIClocktowerScriptRole>,
    scope: ClocktowerReviewRoleScope,
): List<UIClocktowerScriptRole> = when (scope) {
    ClocktowerReviewRoleScope.ALL -> roles.sortedBy { if (it.isInPlay) 0 else 1 }
    ClocktowerReviewRoleScope.IN_PLAY -> roles.filter { it.isInPlay }
    ClocktowerReviewRoleScope.OUT_OF_PLAY -> roles.filter { !it.isInPlay }
}

/**
 * 统一区分四个身份类别颜色：
 * - 镇民：蓝色
 * - 外来者：琥珀金
 * - 爪牙：紫色
 * - 恶魔：猩红
 */
fun UIClocktowerTeam.accentColor(
    night: Boolean = false,
    fallback: Color = if (night) UITableTokens.NightDim else UITableTokens.DayDim,
): Color = when (this) {
    UIClocktowerTeam.TOWNSFOLK -> if (night) UITableTokens.SelfBlueNight else UITableTokens.SelfBlue
    UIClocktowerTeam.OUTSIDER -> if (night) Color(0xFFE6B84C) else UITableTokens.Gold
    UIClocktowerTeam.MINION -> if (night) Color(0xFFB88AF7) else UITableTokens.PoisonPurple
    UIClocktowerTeam.DEMON -> if (night) Color(0xFFFF6B63) else UITableTokens.FateRed
    UIClocktowerTeam.UNKNOWN -> fallback
}

fun UIClocktowerTeam.zhLabel(): String = when (this) {
    UIClocktowerTeam.TOWNSFOLK -> "镇民"
    UIClocktowerTeam.OUTSIDER -> "外来者"
    UIClocktowerTeam.MINION -> "爪牙"
    UIClocktowerTeam.DEMON -> "恶魔"
    UIClocktowerTeam.UNKNOWN -> "未知"
}

data class UIClocktowerNominationEntry(
    val day: Int,
    val nominatorSeat: Int,
    val nomineeSeat: Int,
    val yesVoters: List<Int> = emptyList(),
    val requiredVotes: Int = 0,
    val putOnBlock: Boolean = false,
    val virginTriggered: Boolean = false,
)

data class UIClocktowerTableState(
    val gameId: String?,
    val day: Int,
    val phaseLabel: String,
    val progressLabel: String,
    val isNight: Boolean = false,
    val timeOfDay: UIClocktowerTimeOfDay = if (isNight) UIClocktowerTimeOfDay.NIGHT else UIClocktowerTimeOfDay.DAY,
    val spectating: Boolean = false,
    val isStoryteller: Boolean = false,
    val selfSeat: Int? = null,
    val selfRoleLabel: String? = null,
    val selfTeamLabel: String? = null,
    val selfIsEvil: Boolean = false,
    val selfNotePills: List<String> = emptyList(),
    val winnerLabel: String?,
    val winReason: String?,
    val onTheBlockSeat: Int?,
    val onTheBlockVotes: Int,
    val requiredVotes: Int,
    val activeWhisperPair: UIClocktowerWhisperPair? = null,
    val whisperPairsToday: List<Pair<Int, Int>> = emptyList(),
    val whisperRoomGroupsToday: List<List<Int>> = emptyList(),
    val deadlineMs: Long? = null,
    val activeWhisperRooms: List<Pair<Int, Int>> = emptyList(),
    val activeWhisperGroups: List<List<Int>> = emptyList(),
    val canAdvancePhase: Boolean = false,
    val canSlayerShootInPublic: Boolean = false,
    val slayerTargets: List<UIClocktowerSeat> = emptyList(),
    val seats: List<UIClocktowerSeat>,
    val bubbles: List<UIClocktowerBubble>,
    val live: UIClocktowerLiveBubble?,
    val waiting: UIClocktowerWaiting? = null,
    val humanAction: UIClocktowerHumanAction?,
    val retryPrompt: UIClocktowerRetryPrompt? = null,
    val demonBluffsText: String? = null,
    val selfRoleBanner: String? = null,
    val scriptRoles: List<UIClocktowerScriptRole> = emptyList(),
    val scriptTitle: String = "暗流涌动",
    val distributionLabel: String = "",
    val nominations: List<UIClocktowerNominationEntry> = emptyList(),
    val publicEvents: List<String> = emptyList(),
    val running: Boolean,
    val finished: Boolean,
    val error: String?,
    val autoSpeak: Boolean,
    val speechReady: Boolean,
    val showThinking: Boolean,
    val effectiveShowThinking: Boolean = spectating || isStoryteller || finished || showThinking,
    val hiddenThinkingSeats: Set<Int> = emptySet(),
    val bubbleVisible: Map<Int, Boolean> = emptyMap(),
    val speakingSeat: Int? = null,
    val speechBusy: Boolean = false,
    val decisionSeconds: Int = 0,
    val speechSeconds: Int = 0,
    val totalTokensText: String,
) {
    fun isBubbleVisibleForSeat(seat: Int): Boolean =
        bubbleVisible[seat] ?: (effectiveShowThinking && seat !in hiddenThinkingSeats)
}

internal fun formatClocktowerCountdown(remainingMs: Long): String {
    val totalSec = ((remainingMs.coerceAtLeast(0L) + 999L) / 1000L).toInt()
    val m = totalSec / 60
    val s = totalSec % 60
    return "%02d:%02d".format(m, s)
}

enum class UIClocktowerTurnLimit(val label: String, val hint: String) {
    FAST("快速", "决策 30 秒 / 发言 60 秒"),
    STANDARD("标准", "决策 60 秒 / 发言 90 秒"),
    RELAXED("宽松", "决策 120 秒 / 发言 150 秒"),
    UNLIMITED("不限", "仅受网络超时约束"),
    ;

    val consequence: String
        get() = if (this == UNLIMITED) {
            "不设上限：单个慢模型可能让整局停顿较久"
        } else {
            "超时按兜底继续；同一座位连续两次超时会自动关闭本局深度思考"
        }
}

enum class UIClocktowerPlayerMark(
    val short: String,
    val label: String,
    val hostile: Boolean = false,
) {
    GOOD("好", "善良"),
    TOWNSFOLK("民", "镇民"),
    OUTSIDER("外", "外来者"),
    FORTUNE_TELLER("占", "占卜师"),
    EMPATH("共", "共情者"),
    UNDERTAKER("葬", "送葬者"),
    MONK("僧", "僧侣"),
    SLAYER("猎", "猎手"),
    SAINT("圣", "圣徒"),
    DRUNK("醉", "酒鬼"),
    SUSPECT("疑", "存疑", hostile = true),
    MINION("爪", "爪牙", hostile = true),
    POISONER("毒", "投毒者", hostile = true),
    IMP("魔", "小恶魔", hostile = true),
}

data class UIClocktowerSeatPace(
    val seat: Int,
    val name: String,
    val avatarPath: String? = null,
    val thinkingOn: Boolean,
    val thinkingAvailable: Boolean,
    val lastLabel: String? = null,
    val averageLabel: String? = null,
    val timeoutCount: Int = 0,
    val eliminated: Boolean = false,
    val bubbleVisible: Boolean = true,
    val isHuman: Boolean = false,
    val model: String = "",
)

data class UIClocktowerPace(
    val limit: UIClocktowerTurnLimit,
    val seats: List<UIClocktowerSeatPace> = emptyList(),
    val running: Boolean = false,
    val finished: Boolean = false,
    val totalTimeouts: Int = 0,
)

data class UIClocktowerSwapCandidate(
    val id: String,
    val name: String,
    val model: String,
    val reachable: Boolean = false,
)

fun formatClocktowerSpent(ms: Long): String {
    if (ms <= 0L) return "—"
    val seconds = (ms + 500L) / 1000L
    return when {
        seconds < 1L -> "不到 1s"
        seconds < 60L -> "${seconds}s"
        else -> {
            val minutes = seconds / 60L
            val rest = seconds % 60L
            if (rest == 0L) "$minutes 分" else "$minutes 分 ${rest.toString().padStart(2, '0')} 秒"
        }
    }
}

data class UIClocktowerReviewState(
    val id: String,
    val scriptTitle: String = "暗流涌动",
    val day: Int,
    val winnerLabel: String,
    val evilWon: Boolean = false,
    val winReason: String,
    val demonBluffsText: String,
    val totalTokensText: String,
    val seats: List<UIClocktowerSeat>,
    val roleAbilities: List<UIClocktowerScriptRole> = emptyList(),
    val bubbles: List<UIClocktowerBubble>,
)
