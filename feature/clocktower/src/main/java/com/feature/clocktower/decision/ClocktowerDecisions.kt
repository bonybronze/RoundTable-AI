package com.feature.clocktower.decision

import com.core.ai.structured.StructuredSpec
import kotlinx.serialization.Serializable

@Serializable
data class ClocktowerTargetChoice(
    val target: Int? = null,
    val reason: String = "",
)

@Serializable
data class ClocktowerPairChoice(
    val first: Int,
    val second: Int,
    val reason: String = "",
)

@Serializable
data class ClocktowerVoteChoice(
    val vote: Boolean,
    val reason: String = "",
)

@Serializable
data class ClocktowerWhisperReplyChoice(
    val accept: Boolean,
    val reason: String = "",
)

@Serializable
data class ClocktowerTargetAndRoleChoice(
    val target: Int? = null,
    val role: String = "",
    val reason: String = "",
)

@Serializable
data class ClocktowerRoleChoice(
    val role: String? = null,
    val reason: String = "",
)

@Serializable
data class ClocktowerJugglerGuessesChoice(
    val guesses: List<ClocktowerTargetAndRoleChoice> = emptyList(),
    val reason: String = "",
)

object ClocktowerDecisions {

    fun seatTargetSpec(
        validTargets: List<Int>,
        actionDesc: String,
        allowPass: Boolean = false,
    ): StructuredSpec<ClocktowerTargetChoice> = StructuredSpec(
        instruction = buildString {
            appendLine("请只输出一段合法 JSON，格式如下：")
            if (allowPass) {
                appendLine("""{"target": 座位号或null, "reason": "不超过30字的判断"}""")
                append("target 可填 null（表示放弃/不发动），或从以下座位号中选择：${validTargets.joinToString(", ")}")
            } else {
                appendLine("""{"target": 座位号, "reason": "不超过30字的判断"}""")
                append("target 必须是整数，且只能从以下座位号中选择：${validTargets.joinToString(", ")}")
            }
            appendLine()
            append("行动说明：$actionDesc")
        }.trimIndent(),
        serializer = ClocktowerTargetChoice.serializer(),
        validate = { choice ->
            if (choice.target == null) allowPass else choice.target in validTargets
        },
    )

    fun pairTargetSpec(validTargets: List<Int>): StructuredSpec<ClocktowerPairChoice> = StructuredSpec(
        instruction = """
            请只输出一段合法 JSON，格式如下：
            {"first": 第1个座位号, "second": 第2个座位号, "reason": "不超过30字的理由"}
            first 与 second 必须是不相同的整数，且均属于：${validTargets.joinToString(", ")}。
        """.trimIndent(),
        serializer = ClocktowerPairChoice.serializer(),
        validate = { it.first != it.second && it.first in validTargets && it.second in validTargets },
    )

    fun voteSpec(mustAbstain: Boolean): StructuredSpec<ClocktowerVoteChoice> = StructuredSpec(
        instruction = if (mustAbstain) {
            """
                你受【管家】能力约束且主人本轮未投赞成票，本轮必须弃权（投 false）。
                请只输出一段合法 JSON：{"vote": false, "reason": "管家随主弃权"}
            """.trimIndent()
        } else {
            """
                请只输出一段合法 JSON，表示你是否投出赞成处决票：
                {"vote": true或false, "reason": "不超过30字的判断"}
            """.trimIndent()
        },
        serializer = ClocktowerVoteChoice.serializer(),
        validate = { !mustAbstain || !it.vote },
    )

    fun whisperReplySpec(
        inviterSeat: Int,
        inviterName: String,
        promptOverride: String? = null,
    ): StructuredSpec<ClocktowerWhisperReplyChoice> = StructuredSpec(
        instruction = (promptOverride ?: "$inviterSeat 号「$inviterName」邀请你单独私聊，是否同意进入私聊密室？（选 false 婉拒则直接跳过，不进入密室）") +
            "\n请只输出一段合法 JSON，表示你是否同意：\n" +
            """{"accept": true或false, "reason": "不超过25字的回应"}""",
        serializer = ClocktowerWhisperReplyChoice.serializer(),
    )

    fun targetAndRoleSpec(
        validTargets: List<Int>,
        validRoleNames: List<String>,
        actionDesc: String,
        allowPass: Boolean = false,
    ): StructuredSpec<ClocktowerTargetAndRoleChoice> = StructuredSpec(
        instruction = buildString {
            appendLine("请只输出一段合法 JSON，格式如下：")
            if (allowPass) {
                appendLine("""{"target": 座位号或null, "role": "角色中文名或空串", "reason": "不超过25字的判断"}""")
                appendLine("target 可填 null（跳过）或从以下座位号选择：${validTargets.joinToString(", ")}")
            } else {
                appendLine("""{"target": 座位号, "role": "角色中文名", "reason": "不超过25字的判断"}""")
                appendLine("target 必须选自：${validTargets.joinToString(", ")}")
            }
            appendLine("role 必须选自：${validRoleNames.joinToString("、")}")
            append("行动说明：$actionDesc")
        }.trimIndent(),
        serializer = ClocktowerTargetAndRoleChoice.serializer(),
        validate = { choice ->
            if (choice.target == null) {
                allowPass
            } else {
                choice.target in validTargets && choice.role in validRoleNames
            }
        },
    )

    fun roleChoiceSpec(
        validRoleNames: List<String>,
        actionDesc: String,
        allowPass: Boolean = true,
    ): StructuredSpec<ClocktowerRoleChoice> = StructuredSpec(
        instruction = buildString {
            appendLine("请只输出一段合法 JSON，格式如下：")
            if (allowPass) {
                appendLine("""{"role": "角色中文名或null", "reason": "不超过25字的判断"}""")
                appendLine("role 可填 null（跳过不发动）或必须选自：${validRoleNames.joinToString("、")}")
            } else {
                appendLine("""{"role": "角色中文名", "reason": "不超过25字的判断"}""")
                appendLine("role 必须选自：${validRoleNames.joinToString("、")}")
            }
            append("行动说明：$actionDesc")
        }.trimIndent(),
        serializer = ClocktowerRoleChoice.serializer(),
        validate = { choice ->
            val r = choice.role?.trim().orEmpty()
            if (r.isEmpty()) allowPass else r in validRoleNames
        },
    )

    fun jugglerGuessesSpec(
        validTargets: List<Int>,
        validRoleNames: List<String>,
    ): StructuredSpec<ClocktowerJugglerGuessesChoice> = StructuredSpec(
        instruction = buildString {
            appendLine("请只输出一段合法 JSON，公开猜测最多 5 名玩家的身份（也可传空数组跳过）：")
            appendLine("""{"guesses": [{"target": 座位号, "role": "角色中文名"}], "reason": "不超过25字的判断"}""")
            appendLine("每条猜测的 target 必须选自：${validTargets.joinToString(", ")}")
            appendLine("每条猜测的 role 必须选自：${validRoleNames.joinToString("、")}")
            append("行动说明：首个白天【杂耍艺人】最多可同时公开猜测 5 位玩家的身份，当晚得知命中数量。")
        }.trimIndent(),
        serializer = ClocktowerJugglerGuessesChoice.serializer(),
        validate = { choice ->
            choice.guesses.size <= 5 &&
                choice.guesses.all { g -> g.target != null && g.target in validTargets && g.role in validRoleNames }
        },
    )
}
