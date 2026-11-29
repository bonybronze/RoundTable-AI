package com.feature.undercover.game

import kotlinx.serialization.Serializable

/** 人类玩家占据一个座位时使用的固定 id（与狼人杀口径保持一致）。 */
const val SELF_PLAYER_ID = "__self__"

const val MIN_UNDERCOVER_PLAYERS = 4
const val MAX_UNDERCOVER_PLAYERS = 12

@Serializable
enum class UndercoverRole(val label: String) {
    CIVILIAN("平民"),
    UNDERCOVER("卧底"),
    WHITEBOARD("白板"),
}

@Serializable
enum class UndercoverPhase(val label: String) {
    DESCRIBE("轮流描述"),
    VOTE("放逐投票"),
    TIE_PK_DESCRIBE("平票PK发言"),
    TIE_PK_VOTE("平票PK投票"),
    WHITEBOARD_GUESS("白板爆词反杀"),
    FINISHED("已结束"),
}

@Serializable
enum class UndercoverWinner(val label: String) {
    CIVILIAN("平民阵营获胜"),
    UNDERCOVER("卧底阵营获胜"),
    WHITEBOARD("白板逆袭获胜"),
}

@Serializable
enum class WordCategory(val label: String) {
    ALL("全部分类"),
    DAILY("日常好物"),
    FOOD("美食饮品"),
    CULTURE("文娱职场"),
    NATURE_TECH("自然科技"),
}

@Serializable
enum class SpeechLength(val label: String, val hint: String) {
    BRIEF("简练", "15-35字"),
    STANDARD("适中", "30-65字"),
    RICH("生动", "55-100字"),
}

@Serializable
enum class TurnLimit(val label: String, val seconds: Int) {
    FAST("快节奏", 25),
    STANDARD("标准", 45),
    RELAXED("充裕", 75),
}

@Serializable
data class WordPair(
    val civilian: String,
    val undercover: String,
    val category: WordCategory = WordCategory.DAILY,
)

@Serializable
data class UndercoverPlayer(
    val seat: Int,
    val id: String,
    val name: String,
    val avatarPath: String? = null,
    val role: UndercoverRole,
    val word: String,
    val alive: Boolean = true,
    val eliminatedRound: Int? = null,
) {
    val isHuman: Boolean get() = id == SELF_PLAYER_ID
}

@Serializable
data class UndercoverBallot(
    val round: Int,
    val voterSeat: Int,
    val targetSeat: Int,
    val isPk: Boolean = false,
)

@Serializable
data class UndercoverRoundResult(
    val round: Int,
    val isPk: Boolean = false,
    val tallies: Map<Int, Int> = emptyMap(),
    val eliminatedSeat: Int? = null,
    val pkSeats: List<Int> = emptyList(),
    val summary: String = "",
)

data class RoleConfig(
    val undercoverCount: Int,
    val whiteboardCount: Int,
) {
    fun civilianCount(totalPlayers: Int): Int = totalPlayers - undercoverCount - whiteboardCount
}

object UndercoverRules {

    /**
     * 按总人数给出最耐玩的推荐人数配比。
     * - 4-5人：1 卧底（默认不加白板，可按需自选）
     * - 6人：1 卧底 + 1 白板（若不带白板则为 1 卧底）
     * - 7-9人：2 卧底 + (可选 1 白板)
     * - 10-12人：3 卧底 + (可选 1 白板)
     */
    fun recommended(totalPlayers: Int, includeWhiteboard: Boolean = totalPlayers >= 6): RoleConfig {
        val clamped = totalPlayers.coerceIn(MIN_UNDERCOVER_PLAYERS, MAX_UNDERCOVER_PLAYERS)
        val undercover = when {
            clamped <= 6 -> 1
            clamped <= 9 -> 2
            else -> 3
        }
        val whiteboard = if (includeWhiteboard && clamped >= 5) 1 else 0
        return RoleConfig(undercoverCount = undercover, whiteboardCount = whiteboard)
    }

    /** 校验人数与身份配比是否合法；合法返回 null，否则返回原因。 */
    fun validate(totalPlayers: Int, config: RoleConfig): String? {
        if (totalPlayers < MIN_UNDERCOVER_PLAYERS) return "至少需要 $MIN_UNDERCOVER_PLAYERS 名玩家才能开局"
        if (totalPlayers > MAX_UNDERCOVER_PLAYERS) return "最多支持 $MAX_UNDERCOVER_PLAYERS 名玩家"
        if (config.undercoverCount < 1) return "至少需要 1 名卧底"
        if (config.whiteboardCount !in 0..1) return "白板人数只能为 0 或 1"
        val civs = config.civilianCount(totalPlayers)
        if (civs < 2) return "平民至少需要 2 人"
        if (config.undercoverCount >= civs) return "平民人数必须严格多于卧底人数"
        if (config.undercoverCount + config.whiteboardCount >= civs && config.whiteboardCount > 0 && civs <= config.undercoverCount) {
            return "好人阵营人数不足，请增加玩家或减少卧底"
        }
        return null
    }
}
