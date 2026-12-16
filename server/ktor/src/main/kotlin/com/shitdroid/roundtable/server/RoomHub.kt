package com.shitdroid.roundtable.server

import com.shitdroid.roundtable.protocol.ClientMessage
import com.shitdroid.roundtable.protocol.ErrorPayload
import com.shitdroid.roundtable.protocol.GAME_LOVE_LETTER
import com.shitdroid.roundtable.protocol.GAME_SECRET_NUMBER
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
import java.util.UUID
import kotlin.random.Random
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class SeatSnapshot(
    val id: String,
    val name: String,
    val token: String,
    val guess: Int? = null,
    val connected: Boolean = false,
)

@Serializable
data class RoomSnapshot(
    val roomId: String,
    val nextSeatNumber: Int,
    val revision: Long,
    val roundState: String,
    val target: Int? = null,
    val guesses: Map<String, Int> = emptyMap(),
    val winnerSeatId: String? = null,
    val seats: List<SeatSnapshot> = emptyList(),
    val game: String = GAME_SECRET_NUMBER,
    val loveLetter: LoveLetterSnapshot? = null,
)

/** Public host controls only. Never holds Love Letter hands, deck, peeks or hidden cards. */
data class HostGameView(
    val roundState: String,
    val target: Int?,
    val guessedSeatIds: List<String>,
    val guesses: List<GuessView>,
    val winnerSeatId: String?,
    val game: String = GAME_SECRET_NUMBER,
    val llPhase: String = LlPhase.LOBBY,
    val llRoundNumber: Int = 0,
    val llTokenTarget: Int = 7,
    val llTokens: Map<String, Int> = emptyMap(),
    val llRoundWinnerSeatIds: List<String> = emptyList(),
    val llMatchWinnerSeatId: String? = null,
    val llActivePlayers: List<PlayerView> = emptyList(),
)

class RoomHub(
    val roomId: String,
    private val maxSeats: Int = MAX_SEATS,
    snapshot: RoomSnapshot? = null,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val mutex = Mutex()

    private class Seat(
        val id: String,
        var name: String,
        var token: String,
        var session: DefaultWebSocketServerSession? = null,
        var connected: Boolean = false,
    )

    private val seats = LinkedHashMap<String, Seat>()
    private var revision = 0L
    private var nextSeatNumber = 0

    private var roundState = "LOBBY"
    private var target: Int? = null
    private val guesses = LinkedHashMap<String, Int>()
    private var winnerSeatId: String? = null

    private var game = GAME_SECRET_NUMBER
    private var loveLetter = LoveLetterMatch()

    private val _players = MutableStateFlow<List<PlayerView>>(emptyList())
    val players: StateFlow<List<PlayerView>> = _players.asStateFlow()

    private val _hostGame = MutableStateFlow(
        HostGameView("LOBBY", null, emptyList(), emptyList(), null),
    )
    val hostGame: StateFlow<HostGameView> = _hostGame.asStateFlow()

    init {
        if (snapshot != null && snapshot.roomId == roomId) {
            nextSeatNumber = snapshot.nextSeatNumber
            revision = snapshot.revision
            roundState = snapshot.roundState
            target = snapshot.target
            winnerSeatId = snapshot.winnerSeatId
            game = if (snapshot.game == GAME_LOVE_LETTER) GAME_LOVE_LETTER else GAME_SECRET_NUMBER
            snapshot.loveLetter?.let { saved -> loveLetter.restore(saved) }
            guesses.clear()
            guesses.putAll(snapshot.guesses)
            seats.clear()
            snapshot.seats.forEach { seatSnapshot ->
                seats[seatSnapshot.id] = Seat(
                    id = seatSnapshot.id,
                    name = seatSnapshot.name,
                    token = seatSnapshot.token,
                    session = null,
                    connected = false,
                )
                if (seatSnapshot.guess != null) guesses[seatSnapshot.id] = seatSnapshot.guess
            }
            updateHostGameLocked()
        }
    }

    suspend fun snapshot(): RoomSnapshot = mutex.withLock {
        RoomSnapshot(
            roomId = roomId,
            nextSeatNumber = nextSeatNumber,
            revision = revision,
            roundState = roundState,
            target = target,
            guesses = guesses.toMap(),
            winnerSeatId = winnerSeatId,
            seats = seats.values.map { seat ->
                SeatSnapshot(
                    id = seat.id,
                    name = seat.name,
                    token = seat.token,
                    guess = guesses[seat.id],
                    connected = seat.connected,
                )
            },
            game = game,
            loveLetter = if (game == GAME_LOVE_LETTER || loveLetter.phase != LlPhase.LOBBY) {
                loveLetter.snapshot()
            } else {
                null
            },
        )
    }

    suspend fun handle(session: DefaultWebSocketServerSession, call: ApplicationCall) {
        if (!isSameOrigin(call)) {
            sendError(session, null, "FORBIDDEN_ORIGIN", "Origin does not match this host.")
            session.close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "forbidden origin"))
            return
        }

        var seatId: String? = null
        var leftVoluntarily = false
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

                        var outcomeSeatId: String? = null
                        var outcomeToken: String? = null
                        var outcomeName: String? = null
                        var replacedSession: DefaultWebSocketServerSession? = null
                        var roomFull = false

                        mutex.withLock {
                            val token = join.token
                            val existing = if (token != null) {
                                seats.values.firstOrNull { it.token == token }
                            } else {
                                null
                            }
                            if (existing != null) {
                                if (existing.connected && existing.session != null && existing.session !== session) {
                                    replacedSession = existing.session
                                }
                                existing.session = session
                                existing.connected = true
                                existing.name = name
                                outcomeSeatId = existing.id
                                outcomeToken = existing.token
                                outcomeName = existing.name
                                _players.value = connectedPlayersLocked()
                            } else {
                                if (connectedCountLocked() >= maxSeats) {
                                    roomFull = true
                                } else {
                                    val id = "s${++nextSeatNumber}"
                                    val newToken = newToken()
                                    seats[id] = Seat(id, name, newToken, session, true)
                                    outcomeSeatId = id
                                    outcomeToken = newToken
                                    outcomeName = name
                                    _players.value = connectedPlayersLocked()
                                }
                            }
                        }

                        if (roomFull) {
                            sendError(session, message.requestId, "ROOM_FULL", "This room is full.")
                            continue
                        }
                        val joinedId = outcomeSeatId ?: continue
                        seatId = joinedId
                        send(
                            session,
                            ServerMessage(
                                type = MessageType.JOINED,
                                requestId = message.requestId,
                                joined = JoinedPayload(joinedId, outcomeName ?: name, roomId, outcomeToken ?: ""),
                            ),
                        )
                        val oldSession = replacedSession
                        if (oldSession != null) {
                            runCatching {
                                sendError(
                                    oldSession,
                                    null,
                                    "SEAT_REPLACED",
                                    "This room was opened in another tab. The newest tab now uses this seat.",
                                )
                            }
                            runCatching {
                                oldSession.close(CloseReason(CloseReason.Codes.NORMAL, "replaced"))
                            }
                        }
                        broadcastView()
                    }

                    MessageType.LEAVE -> {
                        val id = seatId ?: continue
                        seatId = null
                        leftVoluntarily = true
                        removeSeatPermanent(id, session)
                    }

                    MessageType.HEARTBEAT -> sendView(session, seatId)

                    MessageType.GUESS -> {
                        val id = seatId ?: continue
                        val value = message.guess?.value
                        if (value == null || value < 1 || value > 100) {
                            sendError(session, message.requestId, "BAD_GUESS", "Guess a number from 1 to 100.")
                            continue
                        }
                        val accepted = mutex.withLock {
                            if (game != GAME_SECRET_NUMBER) return@withLock false
                            if (roundState != "GUESSING") return@withLock false
                            val seat = seats[id]
                            if (seat == null || !seat.connected) return@withLock false
                            if (id in guesses) return@withLock false
                            guesses[id] = value
                            updateHostGameLocked()
                            true
                        }
                        if (accepted) broadcastView()
                    }

                    MessageType.LL_PLAY -> {
                        val id = seatId ?: continue
                        val payload = message.playCard
                        if (payload == null) {
                            sendError(session, message.requestId, "BAD_PLAY", "No card was given.")
                            continue
                        }
                        var playError: String? = null
                        val accepted = mutex.withLock {
                            if (game != GAME_LOVE_LETTER) return@withLock false
                            val error = loveLetter.play(id, payload.cardValue, payload.targetSeatId, payload.guess)
                            if (error != null) {
                                playError = error
                                return@withLock false
                            }
                            updateHostGameLocked()
                            true
                        }
                        if (accepted) {
                            broadcastView()
                        } else {
                            sendError(
                                session,
                                message.requestId,
                                "BAD_PLAY",
                                playError ?: "You cannot play that card now.",
                            )
                        }
                    }

                    else -> sendError(session, message.requestId, "UNKNOWN_TYPE", "Unknown message type.")
                }
            }
        } finally {
            val id = seatId
            if (id != null && !leftVoluntarily) {
                disconnectSeat(id, session)
            }
        }
    }

    /** Switches the lobby game. Allowed only between matches or rounds. */
    suspend fun selectGame(newGame: String) {
        if (newGame != GAME_SECRET_NUMBER && newGame != GAME_LOVE_LETTER) return
        val changed = mutex.withLock {
            if (game == newGame) return@withLock false
            if (roundState != "LOBBY") return@withLock false
            if (loveLetter.phase != LlPhase.LOBBY && loveLetter.phase != LlPhase.MATCH_OVER) {
                return@withLock false
            }
            game = newGame
            target = null
            guesses.clear()
            winnerSeatId = null
            loveLetter = LoveLetterMatch()
            updateHostGameLocked()
            true
        }
        if (changed) broadcastView()
    }

    suspend fun startRound() {
        val started = mutex.withLock {
            if (game != GAME_SECRET_NUMBER) return@withLock false
            roundState = "GUESSING"
            target = Random.nextInt(1, 101)
            guesses.clear()
            winnerSeatId = null
            updateHostGameLocked()
            true
        }
        if (started) broadcastView()
    }

    suspend fun revealRound() {
        val changed = mutex.withLock {
            if (game != GAME_SECRET_NUMBER) return@withLock false
            if (roundState != "GUESSING") return@withLock false
            roundState = "REVEALED"
            winnerSeatId = computeWinner()
            updateHostGameLocked()
            true
        }
        if (changed) broadcastView()
    }

    suspend fun newRound() {
        val changed = mutex.withLock {
            if (game != GAME_SECRET_NUMBER) return@withLock false
            roundState = "LOBBY"
            target = null
            guesses.clear()
            winnerSeatId = null
            updateHostGameLocked()
            true
        }
        if (changed) broadcastView()
    }

    suspend fun startLoveLetterMatch() {
        val started = mutex.withLock {
            if (game != GAME_LOVE_LETTER) return@withLock false
            val connected = seats.values.filter { it.connected }.map { it.id }
            if (!loveLetter.startMatch(connected)) return@withLock false
            updateHostGameLocked()
            true
        }
        if (started) broadcastView()
    }

    suspend fun nextLoveLetterRound() {
        val started = mutex.withLock {
            if (game != GAME_LOVE_LETTER) return@withLock false
            if (!loveLetter.nextRound()) return@withLock false
            updateHostGameLocked()
            true
        }
        if (started) broadcastView()
    }

    suspend fun newLoveLetterMatch() {
        val reset = mutex.withLock {
            if (game != GAME_LOVE_LETTER) return@withLock false
            if (loveLetter.phase == LlPhase.LOBBY) return@withLock false
            loveLetter.resetToLobby()
            updateHostGameLocked()
            true
        }
        if (reset) broadcastView()
    }

    private fun computeWinner(): String? {
        val t = target ?: return null
        if (guesses.isEmpty()) return null
        return guesses.minByOrNull { (_, value) -> kotlin.math.abs(value - t) }?.key
    }

    private fun updateHostGameLocked() {
        // The host phone is not trusted with secrets during a round. It learns
        // the target, the guess values and the winner only after the reveal.
        val revealed = roundState == "REVEALED"
        val publicLoveLetter = loveLetter.viewFor(null)
        _hostGame.value = HostGameView(
            roundState = roundState,
            target = if (revealed) target else null,
            guessedSeatIds = guesses.keys.toList(),
            guesses = if (revealed) {
                guesses.map { (seatId, value) ->
                    val name = seats[seatId]?.name ?: seatId
                    GuessView(seatId, name, value)
                }
            } else {
                emptyList()
            },
            winnerSeatId = if (revealed) winnerSeatId else null,
            game = game,
            llPhase = publicLoveLetter.phase,
            llRoundNumber = publicLoveLetter.roundNumber,
            llTokenTarget = publicLoveLetter.tokenTarget,
            llTokens = publicLoveLetter.tokens,
            llRoundWinnerSeatIds = publicLoveLetter.roundWinnerSeatIds,
            llMatchWinnerSeatId = publicLoveLetter.matchWinnerSeatId,
            llActivePlayers = publicLoveLetter.activeSeatIds.mapNotNull { seatId ->
                seats[seatId]?.let { PlayerView(it.id, it.name) }
            },
        )
    }

    private fun connectedPlayersLocked(): List<PlayerView> =
        seats.values.filter { it.connected }.map { PlayerView(it.id, it.name) }

    private fun connectedCountLocked(): Int = seats.values.count { it.connected }

    private fun newToken(): String = UUID.randomUUID().toString().replace("-", "")

    private suspend fun broadcastView() {
        val targets: List<Pair<DefaultWebSocketServerSession, ViewPayload>>
        mutex.withLock {
            revision += 1
            // Each seat gets its own view so private hands and peeks never reach others.
            targets = seats.values.mapNotNull { seat ->
                seat.session?.let { session -> session to buildViewLocked(seat.id) }
            }
        }
        targets.forEach { (session, view) ->
            runCatching { send(session, ServerMessage(type = MessageType.VIEW, view = view)) }
        }
    }

    private suspend fun sendView(session: DefaultWebSocketServerSession, seatId: String?) {
        val view: ViewPayload = mutex.withLock { buildViewLocked(seatId) }
        send(session, ServerMessage(type = MessageType.VIEW, view = view))
    }

    private fun buildViewLocked(viewerSeatId: String?): ViewPayload {
        val publicTarget = if (roundState == "REVEALED") target else null
        val publicGuesses = if (roundState == "REVEALED") {
            guesses.map { (seatId, value) ->
                GuessView(seatId, seats[seatId]?.name ?: seatId, value)
            }
        } else {
            emptyList()
        }
        return ViewPayload(
            roomId = roomId,
            revision = revision,
            phase = "LOBBY",
            maxSeats = maxSeats,
            players = connectedPlayersLocked(),
            roundState = roundState,
            guessedSeatIds = guesses.keys.toList(),
            target = publicTarget,
            guesses = publicGuesses,
            winnerSeatId = if (roundState == "REVEALED") winnerSeatId else null,
            game = game,
            loveLetter = if (game == GAME_LOVE_LETTER) {
                val base = loveLetter.viewFor(viewerSeatId)
                base.copy(seatNames = base.activeSeatIds.associateWith { seats[it]?.name ?: "Player" })
            } else {
                null
            },
        )
    }

    private suspend fun removeSeatPermanent(seatId: String, session: DefaultWebSocketServerSession) {
        val removed = mutex.withLock {
            val seat = seats[seatId]
            if (seat != null && seat.session === session) {
                seats.remove(seatId)
                guesses.remove(seatId)
                _players.value = connectedPlayersLocked()
                updateHostGameLocked()
                true
            } else {
                false
            }
        }
        if (removed) broadcastView()
    }

    private suspend fun disconnectSeat(seatId: String, session: DefaultWebSocketServerSession) {
        val changed = mutex.withLock {
            val seat = seats[seatId]
            if (seat != null && seat.session === session && seat.connected) {
                seat.connected = false
                seat.session = null
                _players.value = connectedPlayersLocked()
                true
            } else {
                false
            }
        }
        if (changed) broadcastView()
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
