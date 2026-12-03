package com.ui.clocktower.data

enum class UIClocktowerApiState { UNCHECKED, CHECKING, OK, FAILED }

data class UIClocktowerFriend(
    val id: String,
    val name: String,
    val role: String,
    val modelLabel: String,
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
)

enum class UIClocktowerTeam { UNKNOWN, TOWNSFOLK, OUTSIDER, MINION, DEMON }

data class UIClocktowerSeat(
    val seat: Int,
    val name: String,
    val avatarPath: String? = null,
    val alive: Boolean,
    val isHuman: Boolean,
    val isSpeaking: Boolean = false,
    val ghostVoteAvailable: Boolean = false,
    val poisoned: Boolean = false,
    val isRedHerring: Boolean = false,
    val apparentRoleLabel: String = "",
    val trueRoleLabel: String = "",
    val team: UIClocktowerTeam = UIClocktowerTeam.UNKNOWN,
)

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
)

data class UIClocktowerRetryPrompt(
    val seat: Int,
    val message: String,
    val attempt: Int,
)

sealed interface UIClocktowerHumanAction {
    data class PickTarget(
        val title: String,
        val subtitle: String,
        val allowPass: Boolean,
        val targets: List<UIClocktowerSeat>,
    ) : UIClocktowerHumanAction

    data class PickPair(
        val title: String,
        val targets: List<UIClocktowerSeat>,
    ) : UIClocktowerHumanAction

    data class Speak(
        val title: String,
        val hint: String,
    ) : UIClocktowerHumanAction

    data class ClockwiseVote(
        val nominatorSeat: Int,
        val nomineeSeat: Int,
        val yesSoFar: Int,
        val requiredVotes: Int,
        val isGhostVote: Boolean,
        val mustAbstainByButler: Boolean,
    ) : UIClocktowerHumanAction
}

data class UIClocktowerTableState(
    val gameId: String?,
    val day: Int,
    val phaseLabel: String,
    val progressLabel: String,
    val winnerLabel: String?,
    val winReason: String?,
    val onTheBlockSeat: Int?,
    val onTheBlockVotes: Int,
    val requiredVotes: Int,
    val seats: List<UIClocktowerSeat>,
    val bubbles: List<UIClocktowerBubble>,
    val live: UIClocktowerLiveBubble?,
    val humanAction: UIClocktowerHumanAction?,
    val retryPrompt: UIClocktowerRetryPrompt? = null,
    val demonBluffsText: String? = null,
    val selfRoleBanner: String? = null,
    val running: Boolean,
    val finished: Boolean,
    val error: String?,
    val autoSpeak: Boolean,
    val speechReady: Boolean,
    val showThinking: Boolean,
    val totalTokensText: String,
)

data class UIClocktowerReviewState(
    val id: String,
    val day: Int,
    val winnerLabel: String,
    val winReason: String,
    val demonBluffsText: String,
    val totalTokensText: String,
    val seats: List<UIClocktowerSeat>,
    val bubbles: List<UIClocktowerBubble>,
)
