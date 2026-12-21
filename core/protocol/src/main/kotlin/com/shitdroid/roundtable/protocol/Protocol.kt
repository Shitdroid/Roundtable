package com.shitdroid.roundtable.protocol

import kotlinx.serialization.Serializable

/** Wire protocol version. Bump on breaking changes. */
const val PROTOCOL_VERSION = 6

const val MAX_SEATS = 20
const val DEFAULT_PORT = 8080
const val MAX_NAME_LENGTH = 24

const val GAME_SECRET_NUMBER = "SECRET_NUMBER"
const val GAME_LOVE_LETTER = "LOVE_LETTER"
const val GAME_WEREWOLF = "WEREWOLF"
const val LL_MAX_PLAYERS = 4
const val WW_MIN_PLAYERS = 3
const val WW_MAX_PLAYERS = 10
const val WW_MAX_CENTER = 3
const val WW_VOTE_SKIP = "SKIP"

/** Host controls a host browser seat can request with a HOST_ACTION message. */
object HostAction {
    const val SELECT_GAME = "SELECT_GAME"
    const val START_ROUND = "START_ROUND"
    const val REVEAL_ROUND = "REVEAL_ROUND"
    const val NEW_ROUND = "NEW_ROUND"
    const val START_LL_MATCH = "START_LL_MATCH"
    const val NEXT_LL_ROUND = "NEXT_LL_ROUND"
    const val NEW_LL_MATCH = "NEW_LL_MATCH"
    const val SET_WW_DECK = "SET_WW_DECK"
    const val RESET_WW_DECK = "RESET_WW_DECK"
    const val START_WW_MATCH = "START_WW_MATCH"
    const val START_WW_VOTE = "START_WW_VOTE"
    const val FINISH_WW_VOTE = "FINISH_WW_VOTE"
    const val NEW_WW_MATCH = "NEW_WW_MATCH"
    const val RESET_SCOREBOARD = "RESET_SCOREBOARD"
}

/** Werewolf roles and phases shared by the server and the web client. */
object WwRole {
    const val WEREWOLF = "WEREWOLF"
    const val SEER = "SEER"
    const val ROBBER = "ROBBER"
    const val TROUBLEMAKER = "TROUBLEMAKER"
    const val INSOMNIAC = "INSOMNIAC"
    const val DRUNK = "DRUNK"
    const val TANNER = "TANNER"
    const val VILLAGER = "VILLAGER"
}

/** Generic night action kinds. New roles use these instead of new methods. */
object WwActionKind {
    const val INSPECT_ONE = "INSPECT_ONE"
    const val INSPECT_CENTER = "INSPECT_CENTER"
    const val INSPECT_TWO_CENTER = "INSPECT_TWO_CENTER"
    const val SWAP_SELF_OTHER = "SWAP_SELF_OTHER"
    const val SWAP_TWO_OTHERS = "SWAP_TWO_OTHERS"
    const val SWAP_CENTER = "SWAP_CENTER"
}

object WwNoteKind {
    const val TEAMMATE = "TEAMMATE"
    const val SAW_ROLE = "SAW_ROLE"
    const val YOUR_CARD = "YOUR_CARD"
    const val LONE_WEREWOLF = "LONE_WEREWOLF"
    const val ROBBED = "ROBBED"
    const val SWAPPED_TWO = "SWAPPED_TWO"
    const val SWAPPED_CENTER = "SWAPPED_CENTER"
}

/** Kinds of entries in the night timeline shown after the reveal. */
object WwEventKind {
    const val DEALT = "DEALT"
    const val WEREWOLVES = "WEREWOLVES"
    const val LOOKED = "LOOKED"
    const val ROBBED = "ROBBED"
    const val SWAPPED_TWO = "SWAPPED_TWO"
    const val SWAPPED_CENTER = "SWAPPED_CENTER"
    const val INSOMNIAC = "INSOMNIAC"
    const val SKIPPED = "SKIPPED"
}

object WwPhase {
    const val LOBBY = "LOBBY"
    const val NIGHT = "NIGHT"
    const val DISCUSSION = "DISCUSSION"
    const val VOTE = "VOTE"
    const val REVEALED = "REVEALED"
}

object WwSide {
    const val VILLAGE = "VILLAGE"
    const val WEREWOLF = "WEREWOLF"
    const val TANNER = "TANNER"
}

/** Message type strings shared by the host and the guest web client. */
object MessageType {
    // Client -> server
    const val JOIN = "JOIN"
    const val LEAVE = "LEAVE"
    const val HEARTBEAT = "HEARTBEAT"
    const val GUESS = "GUESS"
    const val LL_PLAY = "LL_PLAY"
    const val KICK = "KICK"
    const val HOST_ACTION = "HOST_ACTION"
    const val RENAME = "RENAME"
    const val SET_AVATAR = "SET_AVATAR"
    const val WW_ACTION = "WW_ACTION"
    const val WW_VOTE = "WW_VOTE"
    const val WW_CONTINUE = "WW_CONTINUE"

    // Server -> client
    const val JOINED = "JOINED"
    const val VIEW = "VIEW"
    const val ERROR = "ERROR"

    val clientToServer: Set<String> = setOf(JOIN, LEAVE, HEARTBEAT, GUESS, LL_PLAY, KICK, HOST_ACTION, RENAME, SET_AVATAR, WW_ACTION, WW_VOTE, WW_CONTINUE)
    val serverToClient: Set<String> = setOf(JOINED, VIEW, ERROR)
}

@Serializable
data class GameInfo(
    val id: String,
    val name: String,
)

/** Every game the room can host. Add a game here and give it its own screen and rules. */
object GameCatalog {
    val all: List<GameInfo> = listOf(
        GameInfo(GAME_SECRET_NUMBER, "Secret Number"),
        GameInfo(GAME_LOVE_LETTER, "Love Letter"),
        GameInfo(GAME_WEREWOLF, "Werewolf"),
    )
    val defaultGame: String = GAME_SECRET_NUMBER
    val ids: Set<String> = all.map { it.id }.toSet()

    fun isGame(id: String?): Boolean = id != null && id in ids

    fun nameOf(id: String): String = all.firstOrNull { it.id == id }?.name ?: all.first().name
}

@Serializable
data class ClientMessage(
    val v: Int = PROTOCOL_VERSION,
    val type: String,
    val requestId: String? = null,
    val join: JoinPayload? = null,
    val guess: GuessPayload? = null,
    val playCard: LlPlayPayload? = null,
    val kick: KickPayload? = null,
    val hostAction: HostActionPayload? = null,
    val rename: RenamePayload? = null,
    val avatar: AvatarPayload? = null,
    val wwAction: WwActionPayload? = null,
    val wwVote: WwVotePayload? = null,
)

@Serializable
data class HostActionPayload(
    val action: String,
    val game: String? = null,
    val wwDeck: WwDeckPayload? = null,
)

@Serializable
data class WwDeckPayload(
    val roles: List<String> = emptyList(),
    val centerCount: Int = 0,
)

@Serializable
data class KickPayload(
    val seatId: String,
)

@Serializable
data class RenamePayload(
    val name: String,
)

/** A player's avatar: a short id such as "c3-tree" (palette color 3, tree emblem). The server only checks its shape. */
@Serializable
data class AvatarPayload(
    val avatar: String,
)

@Serializable
data class WwActionPayload(
    val targets: List<String> = emptyList(),
)

@Serializable
data class WwVotePayload(
    val targetSeatId: String? = null,
)

@Serializable
data class JoinPayload(
    val name: String,
    val roomId: String,
    val token: String? = null,
    val hostKey: String? = null,
    val playerId: String? = null,
    val avatar: String? = null,
)

@Serializable
data class GuessPayload(
    val value: Int,
)

@Serializable
data class LlPlayPayload(
    val cardValue: Int,
    val targetSeatId: String? = null,
    val guess: Int? = null,
)

@Serializable
data class JoinedPayload(
    val seatId: String,
    val displayName: String,
    val roomId: String,
    val token: String,
    val playerId: String = "",
)

@Serializable
data class PlayerView(
    val seatId: String,
    val name: String,
    val avatar: String? = null,
)

@Serializable
data class GuessView(
    val seatId: String,
    val name: String,
    val value: Int,
)

@Serializable
data class ScoreboardEntry(
    val playerId: String,
    val name: String,
    val wins: Map<String, Int> = emptyMap(),
)

@Serializable
data class ScoreboardView(
    val entries: List<ScoreboardEntry> = emptyList(),
)

@Serializable
data class WwRoleCard(
    val seatId: String,
    val role: String,
)

@Serializable
data class WwVoteView(
    val voterSeatId: String,
    val targetSeatId: String? = null,
)

@Serializable
data class WwRoleInfo(
    val id: String,
    val name: String,
    val text: String,
    val side: String,
    val nightOrder: Int = 0,
    val actsAtNight: Boolean = false,
    val maxCount: Int = 13,
)

@Serializable
data class WwTarget(
    val id: String,
    val label: String = "",
)

@Serializable
data class WwActionMode(
    val kind: String,
    val label: String,
    val prompt: String,
    val hint: String = "",
    val targets: List<WwTarget> = emptyList(),
    val choose: Int = 1,
    val submitLabel: String = "",
    val invalidMessage: String = "",
)

@Serializable
data class WwActionView(
    val modes: List<WwActionMode> = emptyList(),
    val allowSkip: Boolean = false,
    val skipLabel: String = "",
)

@Serializable
data class WwNoteView(
    val kind: String,
    val seatId: String? = null,
    val label: String? = null,
    val role: String? = null,
    val otherSeatId: String? = null,
)

@Serializable
data class WwTimelineEvent(
    val kind: String,
    val seatId: String? = null,
    val role: String? = null,
    val targets: List<WwTarget> = emptyList(),
    val seen: List<String> = emptyList(),
    /** Every player's card after this step, then the center cards. */
    val cards: List<WwRoleCard> = emptyList(),
    val center: List<String> = emptyList(),
)

@Serializable
data class WerewolfView(
    val phase: String = WwPhase.LOBBY,
    val roundNumber: Int = 0,
    val activeSeatIds: List<String> = emptyList(),
    val seatNames: Map<String, String> = emptyMap(),
    val roleCatalog: List<WwRoleInfo> = emptyList(),
    val deckRoles: List<String> = emptyList(),
    val centerCount: Int = 0,
    val nightStep: String? = null,
    val role: String? = null,
    val notes: List<WwNoteView> = emptyList(),
    val review: List<WwNoteView> = emptyList(),
    val waitingOn: List<String> = emptyList(),
    val timeline: List<WwTimelineEvent> = emptyList(),
    val pendingAction: WwActionView? = null,
    val votedSeatIds: List<String> = emptyList(),
    val myVoteTargetId: String? = null,
    val votes: List<WwVoteView> = emptyList(),
    val finalRoles: List<WwRoleCard> = emptyList(),
    val finalCenterRoles: List<String> = emptyList(),
    val winningSide: String? = null,
    val winnerSeatIds: List<String> = emptyList(),
    val eliminatedSeatId: String? = null,
    val outcomeTitle: String? = null,
    val outcomeDetail: String? = null,
)

@Serializable
data class ViewPayload(
    val roomId: String,
    val revision: Long,
    val phase: String,
    val maxSeats: Int,
    val players: List<PlayerView>,
    val roundState: String = "LOBBY",
    val games: List<GameInfo> = GameCatalog.all,
    val guessedSeatIds: List<String> = emptyList(),
    val target: Int? = null,
    val guesses: List<GuessView> = emptyList(),
    val winnerSeatId: String? = null,
    val game: String = GAME_SECRET_NUMBER,
    val loveLetter: LoveLetterView? = null,
    val werewolf: WerewolfView? = null,
    val scoreboard: ScoreboardView = ScoreboardView(),
    val youAreHost: Boolean = false,
)

@Serializable
data class LlDiscardView(
    val seatId: String,
    val cardValue: Int,
)

@Serializable
data class LlRevealedCard(
    val seatId: String,
    val cardValue: Int,
)

@Serializable
data class LlPeekView(
    val targetSeatId: String,
    val cardValue: Int,
)

@Serializable
data class LlCardInfo(
    val value: Int,
    val name: String,
    val text: String,
    val needsTarget: Boolean = false,
    val needsOpponent: Boolean = false,
    val needsGuess: Boolean = false,
    val forcedByHold: List<Int> = emptyList(),
)

@Serializable
data class LlLastPlayView(
    val actorSeatId: String,
    val cardValue: Int,
    val targetSeatId: String? = null,
    val guessedValue: Int? = null,
    val guardHit: Boolean? = null,
    val revealed: List<LlRevealedCard> = emptyList(),
    val eliminatedSeatId: String? = null,
    val discardedCardValue: Int? = null,
    val drewReplacement: Boolean? = null,
)

@Serializable
data class LoveLetterView(
    val phase: String = "LOBBY",
    val roundNumber: Int = 0,
    val activeSeatIds: List<String> = emptyList(),
    val seatNames: Map<String, String> = emptyMap(),
    val cardCatalog: List<LlCardInfo> = emptyList(),
    val tokens: Map<String, Int> = emptyMap(),
    val tokenTarget: Int = 7,
    val turnSeatId: String? = null,
    val protectedSeatIds: List<String> = emptyList(),
    val eliminatedSeatIds: List<String> = emptyList(),
    val deckCount: Int = 0,
    val setAsideCards: List<Int> = emptyList(),
    val discardPile: List<LlDiscardView> = emptyList(),
    val lastPlay: LlLastPlayView? = null,
    val hand: List<Int> = emptyList(),
    val peeks: List<LlPeekView> = emptyList(),
    val roundWinnerSeatIds: List<String> = emptyList(),
    val roundEndReason: String? = null,
    val revealedHands: List<LlRevealedCard> = emptyList(),
    val matchWinnerSeatId: String? = null,
    val turnSecondsLeft: Int? = null,
)

@Serializable
data class ErrorPayload(
    val code: String,
    val message: String,
)

@Serializable
data class ServerMessage(
    val v: Int = PROTOCOL_VERSION,
    val type: String,
    val requestId: String? = null,
    val joined: JoinedPayload? = null,
    val view: ViewPayload? = null,
    val error: ErrorPayload? = null,
)

@Serializable
data class HealthResponse(
    val status: String,
    val protocol: Int,
    val roomId: String,
    val rooms: Int = 1,
)
