package com.shitdroid.roundtable.protocol

import kotlinx.serialization.Serializable

/** Wire protocol version. Bump on breaking changes. */
const val PROTOCOL_VERSION = 1

const val MAX_SEATS = 20
const val DEFAULT_PORT = 8080
const val MAX_NAME_LENGTH = 24

const val GAME_SECRET_NUMBER = "SECRET_NUMBER"
const val GAME_LOVE_LETTER = "LOVE_LETTER"
const val LL_MAX_PLAYERS = 4

/** Host controls a host browser seat can request with a HOST_ACTION message. */
object HostAction {
    const val SELECT_GAME = "SELECT_GAME"
    const val START_ROUND = "START_ROUND"
    const val REVEAL_ROUND = "REVEAL_ROUND"
    const val NEW_ROUND = "NEW_ROUND"
    const val START_LL_MATCH = "START_LL_MATCH"
    const val NEXT_LL_ROUND = "NEXT_LL_ROUND"
    const val NEW_LL_MATCH = "NEW_LL_MATCH"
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

    // Server -> client
    const val JOINED = "JOINED"
    const val VIEW = "VIEW"
    const val ERROR = "ERROR"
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
)

@Serializable
data class HostActionPayload(
    val action: String,
    val game: String? = null,
)

@Serializable
data class KickPayload(
    val seatId: String,
)

@Serializable
data class JoinPayload(
    val name: String,
    val roomId: String,
    val token: String? = null,
    val hostKey: String? = null,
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
)

@Serializable
data class PlayerView(
    val seatId: String,
    val name: String,
)

@Serializable
data class GuessView(
    val seatId: String,
    val name: String,
    val value: Int,
)

@Serializable
data class ViewPayload(
    val roomId: String,
    val revision: Long,
    val phase: String,
    val maxSeats: Int,
    val players: List<PlayerView>,
    val roundState: String = "LOBBY",
    val guessedSeatIds: List<String> = emptyList(),
    val target: Int? = null,
    val guesses: List<GuessView> = emptyList(),
    val winnerSeatId: String? = null,
    val game: String = GAME_SECRET_NUMBER,
    val loveLetter: LoveLetterView? = null,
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
)
