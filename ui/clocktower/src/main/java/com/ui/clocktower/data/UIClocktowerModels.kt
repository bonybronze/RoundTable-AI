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

enum class UIClocktowerTimeOfDay { DAY, DUSK, NIGHT }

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
    val isRedHerring: Boolean = false,
    val isOnTheBlock: Boolean = false,
    val isKnownEvilMate: Boolean = false,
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

data class UIClocktowerWhisperPair(
    val seatA: Int,
    val nameA: String,
    val avatarA: String? = null,
    val seatB: Int,
    val nameB: String,
    val avatarB: String? = null,
    val canSeeContent: Boolean,
)

data class UIClocktowerTableState(
    val gameId: String?,
    val day: Int,
    val phaseLabel: String,
    val progressLabel: String,
    val isNight: Boolean = false,
    val timeOfDay: UIClocktowerTimeOfDay = if (isNight) UIClocktowerTimeOfDay.NIGHT else UIClocktowerTimeOfDay.DAY,
    val spectating: Boolean = false,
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
    val seats: List<UIClocktowerSeat>,
    val bubbles: List<UIClocktowerBubble>,
    val live: UIClocktowerLiveBubble?,
    val waiting: UIClocktowerWaiting? = null,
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
    val effectiveShowThinking: Boolean = spectating || finished || showThinking,
    val hiddenThinkingSeats: Set<Int> = emptySet(),
    val speakingSeat: Int? = null,
    val speechBusy: Boolean = false,
    val decisionSeconds: Int = 0,
    val speechSeconds: Int = 0,
    val totalTokensText: String,
)

data class UIClocktowerReviewState(
    val id: String,
    val day: Int,
    val winnerLabel: String,
    val evilWon: Boolean = false,
    val winReason: String,
    val demonBluffsText: String,
    val totalTokensText: String,
    val seats: List<UIClocktowerSeat>,
    val bubbles: List<UIClocktowerBubble>,
)
