package com.ui.undercover.data

enum class UIUndercoverApiState { UNCHECKED, CHECKING, OK, FAILED }

data class UIUndercoverFriend(
    val id: String,
    val name: String,
    val role: String,
    val modelLabel: String,
    val avatarPath: String? = null,
    val checkState: UIUndercoverApiState = UIUndercoverApiState.UNCHECKED,
    val checkMessage: String? = null,
)

data class UIUndercoverRecord(
    val id: String,
    val updatedAtText: String,
    val finished: Boolean,
    val round: Int,
    val phaseLabel: String,
    val winnerLabel: String?,
    val playerCount: Int,
    val withHuman: Boolean,
    val wordPairLabel: String?,
)

data class UIUndercoverCategory(
    val key: String,
    val label: String,
    val count: Int,
)

data class UIUndercoverChoiceOption(
    val key: String,
    val label: String,
    val hint: String,
)

enum class UIUndercoverRoleKind { UNKNOWN, CIVILIAN, UNDERCOVER, WHITEBOARD }

data class UIUndercoverSeat(
    val seat: Int,
    val name: String,
    val avatarPath: String? = null,
    val alive: Boolean,
    val isHuman: Boolean,
    val isSpeaking: Boolean = false,
    val roleLabel: String = "",
    val roleKind: UIUndercoverRoleKind = UIUndercoverRoleKind.UNKNOWN,
    val word: String? = null,
    val eliminatedRound: Int? = null,
)

enum class UIUndercoverBubbleKind { SYSTEM, SPEECH, PK_SPEECH, THOUGHT, WHITEBOARD_GUESS }

data class UIUndercoverBubble(
    val id: String,
    val round: Int,
    val seat: Int?,
    val speakerName: String?,
    val speakerAvatar: String? = null,
    val kind: UIUndercoverBubbleKind,
    val text: String,
    val reasoning: String = "",
    val tokenText: String = "",
)

data class UIUndercoverLiveBubble(
    val seat: Int,
    val speakerName: String,
    val speakerAvatar: String? = null,
    val content: String,
    val reasoning: String = "",
)

sealed interface UIUndercoverHumanAction {
    data class Speak(val seat: Int, val round: Int, val isPk: Boolean) : UIUndercoverHumanAction
    data class Vote(val seat: Int, val round: Int, val isPk: Boolean, val candidates: List<UIUndercoverSeat>) : UIUndercoverHumanAction
    data class WhiteboardGuess(val seat: Int, val round: Int) : UIUndercoverHumanAction
}

data class UIUndercoverLiveState(
    val gameId: String,
    val round: Int,
    val phaseLabel: String,
    val statusText: String,
    val speakingOrderText: String,
    val seats: List<UIUndercoverSeat>,
    val mySeat: Int?,
    val myRoleKind: UIUndercoverRoleKind?,
    val myWord: String?,
    val spectating: Boolean,
    val finished: Boolean,
    val winnerLabel: String?,
    val civilianWord: String?,
    val undercoverWord: String?,
    val bubbles: List<UIUndercoverBubble>,
    val liveBubble: UIUndercoverLiveBubble?,
    val humanAction: UIUndercoverHumanAction?,
    val autoSpeak: Boolean,
    val speechReady: Boolean,
    val showThinking: Boolean,
    val speechLengthKey: String,
    val turnLimitKey: String,
    val running: Boolean,
    val error: String?,
)

data class UIUndercoverRoundAudit(
    val round: Int,
    val isPk: Boolean,
    val summary: String,
    val talliesText: String,
)

data class UIUndercoverReviewState(
    val gameId: String,
    val winnerLabel: String,
    val civilianWord: String,
    val undercoverWord: String,
    val categoryLabel: String,
    val playerCount: Int,
    val roundsPlayed: Int,
    val tokenSummary: String,
    val seats: List<UIUndercoverSeat>,
    val audits: List<UIUndercoverRoundAudit>,
    val bubbles: List<UIUndercoverBubble>,
)
