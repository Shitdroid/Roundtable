package com.shitdroid.roundtable.protocol

import kotlinx.serialization.Serializable

/** Wire protocol version. Bump on breaking changes. */
const val PROTOCOL_VERSION = 1

const val MAX_SEATS = 20
const val DEFAULT_PORT = 8080
const val MAX_NAME_LENGTH = 24

/** Message type strings shared by the host and the guest web client. */
object MessageType {
    // Client -> server
    const val JOIN = "JOIN"
    const val LEAVE = "LEAVE"
    const val HEARTBEAT = "HEARTBEAT"
    const val GUESS = "GUESS"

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
)

@Serializable
data class JoinPayload(
    val name: String,
    val roomId: String,
    val token: String? = null,
)

@Serializable
data class GuessPayload(
    val value: Int,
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
