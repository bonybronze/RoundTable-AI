package com.feature.undercover.engine.persistence

import com.feature.undercover.engine.UndercoverTable
import com.feature.undercover.game.SpeechLength
import com.feature.undercover.game.TurnLimit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class UndercoverSnapshot(
    val version: Int = CURRENT_VERSION,
    val table: UndercoverTable,
    val speechLength: SpeechLength = SpeechLength.STANDARD,
    val turnLimit: TurnLimit = TurnLimit.STANDARD,
    val customPrompt: String? = null,
) {
    companion object {
        const val CURRENT_VERSION = 1

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            explicitNulls = false
            encodeDefaults = true
        }

        fun encode(
            table: UndercoverTable,
            speechLength: SpeechLength = SpeechLength.STANDARD,
            turnLimit: TurnLimit = TurnLimit.STANDARD,
            customPrompt: String? = null,
        ): String = json.encodeToString(
            serializer(),
            UndercoverSnapshot(
                version = CURRENT_VERSION,
                table = table,
                speechLength = speechLength,
                turnLimit = turnLimit,
                customPrompt = customPrompt,
            )
        )

        fun decode(raw: String): UndercoverSnapshot? = runCatching {
            val snap = json.decodeFromString(serializer(), raw)
            if (snap.version > CURRENT_VERSION) null else snap
        }.getOrNull()
    }
}
