package com.feature.undercover.decision

import com.core.ai.structured.StructuredSpec
import kotlinx.serialization.Serializable

@Serializable
data class UndercoverVoteChoice(
    val target: Int,
    val reason: String = "",
)

@Serializable
data class UndercoverWordGuess(
    val guess: String,
    val reason: String = "",
)

object UndercoverDecisions {

    fun voteSpec(validTargets: List<Int>): StructuredSpec<UndercoverVoteChoice> = StructuredSpec(
        instruction = """
            请只输出一段 JSON，格式如下（不要附带 Markdown 代码块之外的多余解释）：
            {"target": 座位号, "reason": "不超过35字的心中判断"}
            其中 target 必须是整数，且只能从以下候选座位中选择：${validTargets.joinToString(", ")}。
        """.trimIndent(),
        serializer = UndercoverVoteChoice.serializer(),
        validate = { it.target in validTargets },
    )

    fun whiteboardGuessSpec(): StructuredSpec<UndercoverWordGuess> = StructuredSpec(
        instruction = """
            请只输出一段 JSON，格式如下：
            {"guess": "你猜测的平民底牌词语", "reason": "不超过30字的推理依据"}
            guess 不能为空字符串，只需写出你判断最精准的那个词语本身。
        """.trimIndent(),
        serializer = UndercoverWordGuess.serializer(),
        validate = { it.guess.trim().isNotEmpty() && it.guess.trim().length <= 20 },
    )
}
