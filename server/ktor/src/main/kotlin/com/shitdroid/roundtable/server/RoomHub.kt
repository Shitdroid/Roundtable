package com.shitdroid.roundtable.server

import com.shitdroid.roundtable.protocol.ClientMessage
import com.shitdroid.roundtable.protocol.ErrorPayload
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

/**
 * In-memory lobby for the network spike.
 *
 * One hub per room. A mutex guards the seat table and the revision counter.
 * There are no secrets in this phase: every guest gets the same public lobby view.
 */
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

    private val _players = MutableStateFlow<List<PlayerView>>(emptyList())
    val players: StateFlow<List<PlayerView>> = _players.asStateFlow()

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

                    else -> sendError(session, message.requestId, "UNKNOWN_TYPE", "Unknown message type.")
                }
            }
        } finally {
            seatId?.let { removeSeat(it, session) }
        }
    }

    private suspend fun broadcastView() {
        val targets: List<DefaultWebSocketServerSession>
        val view: ViewPayload
        mutex.withLock {
            revision += 1
            view = ViewPayload(
                roomId = roomId,
                revision = revision,
                phase = "LOBBY",
                maxSeats = maxSeats,
                players = seats.values.map { PlayerView(it.id, it.name) },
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
            ViewPayload(
                roomId = roomId,
                revision = revision,
                phase = "LOBBY",
                maxSeats = maxSeats,
                players = seats.values.map { PlayerView(it.id, it.name) },
            )
        }
        send(session, ServerMessage(type = MessageType.VIEW, view = view))
    }

    private suspend fun removeSeat(seatId: String, session: DefaultWebSocketServerSession) {
        val removed = mutex.withLock {
            val seat = seats[seatId]
            if (seat != null && seat.session === session) {
                seats.remove(seatId)
                _players.value = seats.values.map { PlayerView(it.id, it.name) }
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
