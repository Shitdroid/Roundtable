package com.shitdroid.roundtable.server

import com.shitdroid.roundtable.protocol.ClientMessage
import com.shitdroid.roundtable.protocol.ErrorPayload
import com.shitdroid.roundtable.protocol.GuessPayload
import com.shitdroid.roundtable.protocol.GuessView
import com.shitdroid.roundtable.protocol.JoinedPayload
import com.shitdroid.roundtable.protocol.MAX_NAME_LENGTH
import com.shitdroid.roundtable.protocol.MAX_SEATS
import com.shitdroid.roundtable.protocol.MessageType
import com.shitdroid.roundtable.protocol.PROTOCOL_VERSION
import com.shitdroid.roundtable.protocol.PlayerView
import com.shitdroid.roundtable.protocol.ServerMessage
import com.shitdroid.roundtable.protocol.ViewPayload
import io.ktor.server.application.ApplicationCall
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import java.net.URI
import kotlin.random.Random
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

data class HostGameView(
    val roundState: String,
    val target: Int?,
    val guessedSeatIds: List<String>,
    val guesses: List<GuessView>,
    val winnerSeatId: String?,
)

class RoomHub(
    val roomId: String,
    private val maxSeats: Int = MAX_SEATS,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val mutex = Mutex()
    private val seats = LinkedHashMap<String, Seat>()
    private var revision = 0L
    private var nextSeatNumber = 0

    private var roundState = "LOBBY"
    private var target: Int? = null
    private val guesses = LinkedHashMap<String, Int>()
    private var winnerSeatId: String? = null

    private val _players = MutableStateFlow<List<PlayerView>>(emptyList())
    val players: StateFlow<List<PlayerView>> = _players.asStateFlow()

    private val _hostGame = MutableStateFlow(
        HostGameView("LOBBY", null, emptyList(), emptyList(), null),
    )
    val hostGame: StateFlow<HostGameView> = _hostGame.asStateFlow()

    private class Seat(
        val id: String,
        val name: String,
        val session: DefaultWebSocketServerSession,
    )

    suspend fun handle(session: DefaultWebSocketServerSession, call: ApplicationCall) {
        if (!isSameOrigin(call)) {
            sendError(session, null, "FORBIDDEN_ORIGIN", "Origin does not match this host.")
            session.close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "forbidden origin"))
            return
        }

        var seatId: String? = null
        try {
            for (frame in session.incoming) {
                if (frame !is Frame.Text) continue
                val message = try {
                    json.decodeFromString(ClientMessage.serializer(), frame.readText())
                } catch (_: Exception) {
                    sendError(session, null, "BAD_MESSAGE", "Message is not valid JSON for this protocol.")
                    continue
                }
                if (message.v != PROTOCOL_VERSION) {
                    sendError(session, message.requestId, "UPDATE_REQUIRED", "Unsupported protocol version.")
                    continue
                }

                when (message.type) {
                    MessageType.JOIN -> {
                        if (seatId != null) {
                            sendError(session, message.requestId, "ALREADY_JOINED", "This connection already has a seat.")
                            continue
                        }
                        val join = message.join
                        if (join == null || !join.roomId.equals(roomId, ignoreCase = true)) {
                            sendError(session, message.requestId, "ROOM_NOT_FOUND", "That room is not hosted here.")
                            continue
                        }
                        val name = sanitizeName(join.name)
                        if (name == null) {
                            sendError(
                                session,
                                message.requestId,
                                "BAD_NAME",
                                "Enter a name with 1 to $MAX_NAME_LENGTH characters.",
                            )
                            continue
                        }
                        val newSeatId = mutex.withLock {
                            if (seats.size >= maxSeats) {
                                null
                            } else {
                                val id = "s${++nextSeatNumber}"
                                seats[id] = Seat(id, name, session)
                                _players.value = seats.values.map { PlayerView(it.id, it.name) }
                                id
                            }
                        }
                        if (newSeatId == null) {
                            sendError(session, message.requestId, "ROOM_FULL", "This room is full.")
                            continue
                        }
                        seatId = newSeatId
                        send(
                            session,
                            ServerMessage(
                                type = MessageType.JOINED,
                                requestId = message.requestId,
                                joined = JoinedPayload(newSeatId, name, roomId),
                            ),
                        )
                        broadcastView()
                    }

                    MessageType.LEAVE -> {
                        val id = seatId ?: continue
                        seatId = null
                        removeSeat(id, session)
                    }

                    MessageType.HEARTBEAT -> sendView(session)

                    MessageType.GUESS -> {
                        val id = seatId ?: continue
                        val value = message.guess?.value
                        if (value == null || value < 1 || value > 100) {
                            sendError(session, message.requestId, "BAD_GUESS", "Guess a number from 1 to 100.")
                            continue
                        }
                        val accepted = mutex.withLock {
                            if (roundState != "GUESSING") return@withLock false
                            if (id in guesses) return@withLock false
                            guesses[id] = value
                            updateHostGameLocked()
                            true
                        }
                        if (accepted) broadcastView()
                    }

                    else -> sendError(session, message.requestId, "UNKNOWN_TYPE", "Unknown message type.")
                }
            }
        } finally {
            seatId?.let { removeSeat(it, session) }
        }
    }

    suspend fun startRound() {
        mutex.withLock {
            roundState = "GUESSING"
            target = Random.nextInt(1, 101)
            guesses.clear()
            winnerSeatId = null
            updateHostGameLocked()
        }
        broadcastView()
    }

    suspend fun revealRound() {
        mutex.withLock {
            if (roundState != "GUESSING") return
            roundState = "REVEALED"
            winnerSeatId = computeWinner()
            updateHostGameLocked()
        }
        broadcastView()
    }

    suspend fun newRound() {
        mutex.withLock {
            roundState = "LOBBY"
            target = null
            guesses.clear()
            winnerSeatId = null
            updateHostGameLocked()
        }
        broadcastView()
    }

    private fun computeWinner(): String? {
        val t = target ?: return null
        if (guesses.isEmpty()) return null
        return guesses.minByOrNull { (_, value) -> kotlin.math.abs(value - t) }?.key
    }

    private fun updateHostGameLocked() {
        _hostGame.value = HostGameView(
            roundState = roundState,
            target = target,
            guessedSeatIds = guesses.keys.toList(),
            guesses = guesses.map { (seatId, value) ->
                val name = seats[seatId]?.name ?: seatId
                GuessView(seatId, name, value)
            },
            winnerSeatId = winnerSeatId,
        )
    }

    private suspend fun broadcastView() {
        val targets: List<DefaultWebSocketServerSession>
        val view: ViewPayload
        mutex.withLock {
            revision += 1
            val publicTarget = if (roundState == "REVEALED") target else null
            val publicGuesses = if (roundState == "REVEALED") {
                guesses.map { (seatId, value) ->
                    GuessView(seatId, seats[seatId]?.name ?: seatId, value)
                }
            } else {
                emptyList()
            }
            view = ViewPayload(
                roomId = roomId,
                revision = revision,
                phase = "LOBBY",
                maxSeats = maxSeats,
                players = seats.values.map { PlayerView(it.id, it.name) },
                roundState = roundState,
                guessedSeatIds = guesses.keys.toList(),
                target = publicTarget,
                guesses = publicGuesses,
                winnerSeatId = if (roundState == "REVEALED") winnerSeatId else null,
            )
            targets = seats.values.map { it.session }
        }
        val message = ServerMessage(type = MessageType.VIEW, view = view)
        targets.forEach { session ->
            runCatching { send(session, message) }
        }
    }

    private suspend fun sendView(session: DefaultWebSocketServerSession) {
        val view: ViewPayload = mutex.withLock {
            val publicTarget = if (roundState == "REVEALED") target else null
            val publicGuesses = if (roundState == "REVEALED") {
                guesses.map { (seatId, value) ->
                    GuessView(seatId, seats[seatId]?.name ?: seatId, value)
                }
            } else {
                emptyList()
            }
            ViewPayload(
                roomId = roomId,
                revision = revision,
                phase = "LOBBY",
                maxSeats = maxSeats,
                players = seats.values.map { PlayerView(it.id, it.name) },
                roundState = roundState,
                guessedSeatIds = guesses.keys.toList(),
                target = publicTarget,
                guesses = publicGuesses,
                winnerSeatId = if (roundState == "REVEALED") winnerSeatId else null,
            )
        }
        send(session, ServerMessage(type = MessageType.VIEW, view = view))
    }

    private suspend fun removeSeat(seatId: String, session: DefaultWebSocketServerSession) {
        val removed = mutex.withLock {
            val seat = seats[seatId]
            if (seat != null && seat.session === session) {
                seats.remove(seatId)
                guesses.remove(seatId)
                _players.value = seats.values.map { PlayerView(it.id, it.name) }
                updateHostGameLocked()
                true
            } else {
                false
            }
        }
        if (removed) broadcastView()
    }

    private suspend fun send(session: DefaultWebSocketServerSession, message: ServerMessage) {
        session.send(Frame.Text(json.encodeToString(ServerMessage.serializer(), message)))
    }

    private suspend fun sendError(
        session: DefaultWebSocketServerSession,
        requestId: String?,
        code: String,
        message: String,
    ) {
        send(
            session,
            ServerMessage(
                type = MessageType.ERROR,
                requestId = requestId,
                error = ErrorPayload(code, message),
            ),
        )
    }

    private fun sanitizeName(raw: String): String? {
        val cleaned = raw
            .filter { !it.isISOControl() }
            .trim()
            .replace(Regex("\\s+"), " ")
        return cleaned.takeIf { it.isNotEmpty() }?.take(MAX_NAME_LENGTH)
    }

    private fun isSameOrigin(call: ApplicationCall): Boolean {
        val origin = call.request.headers["Origin"] ?: return true
        if (origin == "null") return false
        val originHost = runCatching { URI(origin).host }.getOrNull() ?: return false
        val hostHeader = call.request.headers["Host"] ?: return false
        val hostName = if (hostHeader.startsWith("[")) {
            hostHeader.substringBefore("]") + "]"
        } else {
            hostHeader.substringBefore(":")
        }
        return originHost.equals(hostName, ignoreCase = true)
    }
}
