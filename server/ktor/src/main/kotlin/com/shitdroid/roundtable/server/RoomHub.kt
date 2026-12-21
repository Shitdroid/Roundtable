package com.shitdroid.roundtable.server

import com.shitdroid.roundtable.protocol.ClientMessage
import com.shitdroid.roundtable.protocol.ErrorPayload
import com.shitdroid.roundtable.protocol.GAME_LOVE_LETTER
import com.shitdroid.roundtable.protocol.GAME_SECRET_NUMBER
import com.shitdroid.roundtable.protocol.GAME_WEREWOLF
import com.shitdroid.roundtable.protocol.GameCatalog
import com.shitdroid.roundtable.protocol.GuessView
import com.shitdroid.roundtable.protocol.HostAction
import com.shitdroid.roundtable.protocol.JoinedPayload
import com.shitdroid.roundtable.protocol.MAX_NAME_LENGTH
import com.shitdroid.roundtable.protocol.MAX_SEATS
import com.shitdroid.roundtable.protocol.MessageType
import com.shitdroid.roundtable.protocol.PROTOCOL_VERSION
import com.shitdroid.roundtable.protocol.PlayerView
import com.shitdroid.roundtable.protocol.ScoreboardEntry
import com.shitdroid.roundtable.protocol.ScoreboardView
import com.shitdroid.roundtable.protocol.ServerMessage
import com.shitdroid.roundtable.protocol.ViewPayload
import com.shitdroid.roundtable.protocol.WerewolfView
import com.shitdroid.roundtable.protocol.WwPhase
import io.ktor.server.application.ApplicationCall
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import java.net.URI
import java.util.UUID
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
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
    val playerId: String = "",
    val isHost: Boolean = false,
    val avatar: String? = null,
)

@Serializable
data class ScoreEntrySnapshot(
    val playerId: String,
    val name: String,
    val wins: Map<String, Int> = emptyMap(),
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
    val werewolf: WerewolfSnapshot? = null,
    val scoreboard: List<ScoreEntrySnapshot> = emptyList(),
    val turnDeadlineAtMs: Long? = null,
)

/** Public host controls only. Never holds Love Letter hands, Werewolf roles or hidden cards. */
data class HostGameView(
    val roundState: String,
    val target: Int?,
    val guessedSeatIds: List<String>,
    val guesses: List<GuessView>,
    val winnerSeatId: String?,
    val game: String = GAME_SECRET_NUMBER,
    val phaseLabel: String = "Lobby",
    val inPlay: Boolean = false,
    val llPhase: String = LlPhase.LOBBY,
    val llRoundNumber: Int = 0,
    val llTokenTarget: Int = 7,
    val llTokens: Map<String, Int> = emptyMap(),
    val llRoundWinnerSeatIds: List<String> = emptyList(),
    val llMatchWinnerSeatId: String? = null,
    val llActivePlayers: List<PlayerView> = emptyList(),
    val wwPhase: String = WwPhase.LOBBY,
    val wwRoundNumber: Int = 0,
    val wwActivePlayers: List<PlayerView> = emptyList(),
    val wwWinnerSeatIds: List<String> = emptyList(),
    val hostSeatId: String? = null,
    val hostName: String? = null,
    val scoreRevision: Int = 0,
)

class RoomHub(
    val roomId: String,
    private val maxSeats: Int = MAX_SEATS,
    snapshot: RoomSnapshot? = null,
    private val clock: () -> Long = System::currentTimeMillis,
    private val turnMillis: Long = DEFAULT_TURN_MILLIS,
    private val timerScope: CoroutineScope? = null,
    private val random: Random = Random.Default,
) {
    /** Secret shared with the connector phone. A join with it makes that seat the host. */
    val hostKey: String = UUID.randomUUID().toString().replace("-", "")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val mutex = Mutex()

    private class Seat(
        val id: String,
        var name: String,
        var avatar: String?,
        var token: String,
        val playerId: String,
        var session: DefaultWebSocketServerSession? = null,
        var connected: Boolean = false,
        var isHost: Boolean = false,
    )

    private class ScoreEntry(
        val playerId: String,
        var name: String,
        val wins: MutableMap<String, Int> = linkedMapOf(),
    )

    private val seats = LinkedHashMap<String, Seat>()
    private val scoreboard = LinkedHashMap<String, ScoreEntry>()
    private var revision = 0L
    private var nextSeatNumber = 0
    private var scoreRevision = 0

    private var roundState = "LOBBY"
    private var target: Int? = null
    private val guesses = LinkedHashMap<String, Int>()
    private var winnerSeatId: String? = null

    private var game = GAME_SECRET_NUMBER
    private var loveLetter = LoveLetterMatch()
    private var werewolf = WerewolfMatch()
    private var scoredLlMatchWinner: String? = null
    private var scoredWwRound = 0

    private var activeTurnKey: String? = null
    private var turnDeadlineAtMs: Long? = null
    private var turnTimerJob: Job? = null

    private val _players = MutableStateFlow<List<PlayerView>>(emptyList())
    val players: StateFlow<List<PlayerView>> = _players.asStateFlow()

    private val _hostGame = MutableStateFlow(
        HostGameView(
            roundState = "LOBBY",
            target = null,
            guessedSeatIds = emptyList(),
            guesses = emptyList(),
            winnerSeatId = null,
        ),
    )
    val hostGame: StateFlow<HostGameView> = _hostGame.asStateFlow()

    init {
        if (snapshot != null && snapshot.roomId == roomId) {
            nextSeatNumber = snapshot.nextSeatNumber
            revision = snapshot.revision
            roundState = snapshot.roundState
            target = snapshot.target
            winnerSeatId = snapshot.winnerSeatId
            game = if (GameCatalog.isGame(snapshot.game)) snapshot.game else GameCatalog.defaultGame
            snapshot.loveLetter?.let { saved -> loveLetter.restore(saved) }
            snapshot.werewolf?.let { saved -> werewolf.restore(saved) }
            if (game == GAME_LOVE_LETTER && loveLetter.phase == LlPhase.PLAYING && loveLetter.turnSeatId != null) {
                activeTurnKey = turnKeyLocked()
                turnDeadlineAtMs = snapshot.turnDeadlineAtMs ?: (clock() + turnMillis)
            }
            guesses.clear()
            guesses.putAll(snapshot.guesses)
            seats.clear()
            snapshot.seats.forEach { seatSnapshot ->
                seats[seatSnapshot.id] = Seat(
                    id = seatSnapshot.id,
                    name = seatSnapshot.name,
                    avatar = sanitizeAvatar(seatSnapshot.avatar),
                    token = seatSnapshot.token,
                    playerId = seatSnapshot.playerId.ifBlank { seatSnapshot.token },
                    session = null,
                    connected = false,
                    isHost = seatSnapshot.isHost,
                )
                if (seatSnapshot.guess != null) guesses[seatSnapshot.id] = seatSnapshot.guess
            }
            // Older snapshots did not save the host flag: the first seat becomes host.
            if (seats.isNotEmpty() && seats.values.none { it.isHost }) {
                (seats.values.firstOrNull { it.connected } ?: seats.values.first()).isHost = true
            }
            scoreboard.clear()
            snapshot.scoreboard.forEach { entry ->
                val key = entry.playerId.ifBlank { newToken() }
                scoreboard[key] = ScoreEntry(key, entry.name, LinkedHashMap(entry.wins))
            }
            scoredLlMatchWinner = loveLetter.viewFor(null).matchWinnerSeatId
            scoredWwRound = if (werewolf.phase == WwPhase.REVEALED) werewolf.viewFor(null).roundNumber else 0
            scoreRevision = snapshot.scoreboard.size
            updateHostGameLocked()
            scheduleTurnTimerLocked()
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
                    avatar = seat.avatar,
                    token = seat.token,
                    guess = guesses[seat.id],
                    connected = seat.connected,
                    playerId = seat.playerId,
                    isHost = seat.isHost,
                )
            },
            game = game,
            loveLetter = if (game == GAME_LOVE_LETTER || loveLetter.phase != LlPhase.LOBBY) {
                loveLetter.snapshot()
            } else {
                null
            },
            werewolf = if (game == GAME_WEREWOLF || werewolf.phase != WwPhase.LOBBY) {
                werewolf.snapshot()
            } else {
                null
            },
            scoreboard = scoreboard.values.map { entry ->
                ScoreEntrySnapshot(entry.playerId, entry.name, entry.wins.toMap())
            },
            turnDeadlineAtMs = if (game == GAME_LOVE_LETTER && loveLetter.phase == LlPhase.PLAYING) {
                turnDeadlineAtMs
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
                        var outcomePlayerId: String? = null
                        var replacedSession: DefaultWebSocketServerSession? = null
                        var roomFull = false
                        var nameTaken = false

                        mutex.withLock {
                            val token = join.token
                            val existing = if (token != null) {
                                seats.values.firstOrNull { it.token == token }
                            } else {
                                null
                            }
                            val wantsHost = join.hostKey != null && join.hostKey == hostKey
                            if (nameInUseLocked(name, existing?.id, sanitizePlayerId(join.playerId) ?: join.playerId)) {
                                nameTaken = true
                            } else if (existing != null) {
                                if (existing.connected && existing.session != null && existing.session !== session) {
                                    replacedSession = existing.session
                                }
                                existing.session = session
                                existing.connected = true
                                existing.name = name
                                sanitizeAvatar(join.avatar)?.let { existing.avatar = it }
                                // The first player in a room is its host. A valid
                                // connector key claims the host role for the play room.
                                if (wantsHost || seats.values.none { it.isHost }) {
                                    claimHostLocked(existing.id)
                                }
                                upsertScoreboardNameLocked(existing.playerId, name)
                                outcomeSeatId = existing.id
                                outcomeToken = existing.token
                                outcomeName = existing.name
                                outcomePlayerId = existing.playerId
                                _players.value = connectedPlayersLocked()
                                updateHostGameLocked()
                            } else {
                                if (connectedCountLocked() >= maxSeats) {
                                    roomFull = true
                                } else {
                                    val id = "s${++nextSeatNumber}"
                                    val newToken = newToken()
                                    val newPlayerId = sanitizePlayerId(join.playerId)
                                        ?: join.playerId?.takeIf { it.isNotBlank() && it.length <= 64 }
                                        ?: newToken
                                    val isHost = wantsHost || seats.values.none { it.isHost }
                                    if (isHost) {
                                        seats.values.forEach { it.isHost = false }
                                    }
                                    seats[id] = Seat(id, name, sanitizeAvatar(join.avatar), newToken, newPlayerId, session, true, isHost)
                                    upsertScoreboardNameLocked(newPlayerId, name)
                                    outcomeSeatId = id
                                    outcomeToken = newToken
                                    outcomeName = name
                                    outcomePlayerId = newPlayerId
                                    _players.value = connectedPlayersLocked()
                                    updateHostGameLocked()
                                }
                            }
                        }

                        if (nameTaken) {
                            sendError(
                                session,
                                message.requestId,
                                "NAME_TAKEN",
                                "Someone at this table already uses that name. Pick another.",
                            )
                            continue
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
                                joined = JoinedPayload(
                                    seatId = joinedId,
                                    displayName = outcomeName ?: name,
                                    roomId = roomId,
                                    token = outcomeToken ?: "",
                                    playerId = outcomePlayerId ?: "",
                                ),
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

                    MessageType.RENAME -> {
                        val id = seatId ?: continue
                        val newName = sanitizeName(message.rename?.name.orEmpty())
                        if (newName == null) {
                            sendError(
                                session,
                                message.requestId,
                                "BAD_NAME",
                                "Enter a name with 1 to $MAX_NAME_LENGTH characters.",
                            )
                            continue
                        }
                        var renameTaken = false
                        val renamed = mutex.withLock {
                            val seat = seats[id] ?: return@withLock false
                            if (nameInUseLocked(newName, id, seat.playerId)) {
                                renameTaken = true
                                return@withLock false
                            }
                            seat.name = newName
                            upsertScoreboardNameLocked(seat.playerId, newName)
                            _players.value = connectedPlayersLocked()
                            updateHostGameLocked()
                            true
                        }
                        if (renameTaken) {
                            sendError(
                                session,
                                message.requestId,
                                "NAME_TAKEN",
                                "Someone at this table already uses that name. Pick another.",
                            )
                        } else if (renamed) {
                            broadcastView()
                        }
                    }

                    MessageType.SET_AVATAR -> {
                        val id = seatId ?: continue
                        val avatar = sanitizeAvatar(message.avatar?.avatar)
                        if (avatar == null) {
                            sendError(session, message.requestId, "BAD_AVATAR", "Pick an avatar from the list.")
                            continue
                        }
                        val changed = mutex.withLock {
                            val seat = seats[id] ?: return@withLock false
                            seat.avatar = avatar
                            _players.value = connectedPlayersLocked()
                            true
                        }
                        if (changed) broadcastView()
                    }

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
                            scheduleTurnTimerLocked()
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

                    MessageType.WW_ACTION -> {
                        val id = seatId ?: continue
                        actWerewolf(session, message.requestId, id) { seat ->
                            werewolf.submitAction(seat, message.wwAction?.targets.orEmpty())
                        }
                    }

                    MessageType.WW_CONTINUE -> {
                        val id = seatId ?: continue
                        actWerewolf(session, message.requestId, id) { seat ->
                            val forced = message.wwAction?.targets.orEmpty()
                            val isHost = seats[seat]?.isHost == true
                            val ok = if (forced.isNotEmpty() && isHost) {
                                forced.map { werewolf.acknowledge(it) }.any { it }
                            } else {
                                werewolf.acknowledge(seat)
                            }
                            if (ok) null else "There is nothing to continue."
                        }
                    }

                    MessageType.WW_VOTE -> {
                        val id = seatId ?: continue
                        actWerewolf(session, message.requestId, id) { seat ->
                            werewolf.vote(seat, message.wwVote?.targetSeatId)
                        }
                    }

                    MessageType.KICK -> {
                        val id = seatId ?: continue
                        val targetId = message.kick?.seatId
                        if (targetId.isNullOrBlank()) {
                            sendError(session, message.requestId, "BAD_KICK", "Choose a player to remove.")
                            continue
                        }
                        if (targetId == id) {
                            sendError(session, message.requestId, "BAD_KICK", "You cannot remove yourself. Leave the room instead.")
                            continue
                        }
                        val kickError = kickSeat(targetId, byHostSeatId = id)
                        if (kickError != null) {
                            sendError(session, message.requestId, "CANNOT_KICK", kickError)
                        }
                    }

                    MessageType.HOST_ACTION -> {
                        val id = seatId ?: continue
                        val isHost = mutex.withLock { seats[id]?.isHost == true }
                        if (!isHost) {
                            sendError(session, message.requestId, "CANNOT_HOST_ACTION", "Only the host can do that.")
                            continue
                        }
                        val payload = message.hostAction
                        if (payload == null) {
                            sendError(session, message.requestId, "BAD_ACTION", "No host action was given.")
                            continue
                        }
                        when (payload.action) {
                            HostAction.SELECT_GAME -> {
                                val nextGame = payload.game
                                if (nextGame == null || !GameCatalog.isGame(nextGame)) {
                                    val names = GameCatalog.all.joinToString(", ") { it.name }
                                    sendError(session, message.requestId, "BAD_ACTION", "Choose one of these games: $names.")
                                } else {
                                    selectGame(nextGame)
                                }
                            }
                            HostAction.START_ROUND -> startRound()
                            HostAction.REVEAL_ROUND -> revealRound()
                            HostAction.NEW_ROUND -> newRound()
                            HostAction.START_LL_MATCH -> startLoveLetterMatch()
                            HostAction.NEXT_LL_ROUND -> nextLoveLetterRound()
                            HostAction.NEW_LL_MATCH -> newLoveLetterMatch()
                            HostAction.SET_WW_DECK -> setWerewolfDeck(
                                payload.wwDeck?.roles.orEmpty(),
                                payload.wwDeck?.centerCount ?: 0,
                            )
                            HostAction.RESET_WW_DECK -> resetWerewolfDeck()
                            HostAction.START_WW_MATCH -> startWerewolfMatch()
                            HostAction.START_WW_VOTE -> startWerewolfVote()
                            HostAction.FINISH_WW_VOTE -> finishWerewolfVote()
                            HostAction.NEW_WW_MATCH -> newWerewolfMatch()
                            HostAction.RESET_SCOREBOARD -> resetScoreboard()
                            else -> sendError(session, message.requestId, "BAD_ACTION", "Unknown host action.")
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

    private suspend fun actWerewolf(
        session: DefaultWebSocketServerSession,
        requestId: String?,
        seatId: String,
        action: (String) -> String?,
    ) {
        var moveError: String? = null
        val accepted = mutex.withLock {
            if (game != GAME_WEREWOLF) {
                moveError = "Werewolf is not the current game."
                return@withLock false
            }
            val error = action(seatId)
            if (error != null) {
                moveError = error
                return@withLock false
            }
            updateHostGameLocked()
            true
        }
        if (accepted) {
            broadcastView()
        } else {
            sendError(session, requestId, "BAD_MOVE", moveError ?: "You cannot do that now.")
        }
    }

    /** Switches the lobby game. Allowed only between matches or rounds. */
    suspend fun selectGame(newGame: String) {
        if (!GameCatalog.isGame(newGame)) return
        val changed = mutex.withLock {
            if (game == newGame) return@withLock false
            if (roundState != "LOBBY") return@withLock false
            if (loveLetter.phase != LlPhase.LOBBY && loveLetter.phase != LlPhase.MATCH_OVER) {
                return@withLock false
            }
            if (werewolf.phase != WwPhase.LOBBY && werewolf.phase != WwPhase.REVEALED) {
                return@withLock false
            }
            game = newGame
            target = null
            guesses.clear()
            winnerSeatId = null
            loveLetter = LoveLetterMatch()
            werewolf = WerewolfMatch()
            scoredLlMatchWinner = null
            scoredWwRound = 0
            updateHostGameLocked()
            scheduleTurnTimerLocked()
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
            winnerSeatId?.let { addWinLocked(it, GAME_SECRET_NUMBER) }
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
            scheduleTurnTimerLocked()
            true
        }
        if (started) broadcastView()
    }

    suspend fun nextLoveLetterRound() {
        val started = mutex.withLock {
            if (game != GAME_LOVE_LETTER) return@withLock false
            if (!loveLetter.nextRound()) return@withLock false
            updateHostGameLocked()
            scheduleTurnTimerLocked()
            true
        }
        if (started) broadcastView()
    }

    suspend fun newLoveLetterMatch() {
        val reset = mutex.withLock {
            if (game != GAME_LOVE_LETTER) return@withLock false
            if (loveLetter.phase == LlPhase.LOBBY) return@withLock false
            loveLetter.resetToLobby()
            scoredLlMatchWinner = null
            updateHostGameLocked()
            scheduleTurnTimerLocked()
            true
        }
        if (reset) broadcastView()
    }

    suspend fun setWerewolfDeck(roles: List<String>, centerCount: Int) {
        val changed = mutex.withLock {
            if (game != GAME_WEREWOLF) return@withLock false
            if (!werewolf.setDeck(roles, centerCount)) return@withLock false
            updateHostGameLocked()
            true
        }
        if (changed) broadcastView()
    }

    suspend fun resetWerewolfDeck() {
        val changed = mutex.withLock {
            if (game != GAME_WEREWOLF) return@withLock false
            werewolf.clearDeckChoice()
            updateHostGameLocked()
            true
        }
        if (changed) broadcastView()
    }

    /**
     * True if another player already has this name, ignoring case. A seat that is offline and
     * belongs to the same person (same player id) does not count, so they can come back.
     */
    private fun nameInUseLocked(name: String, ownSeatId: String?, playerId: String?): Boolean =
        seats.values.any { seat ->
            seat.id != ownSeatId &&
                seat.name.equals(name, ignoreCase = true) &&
                !(!seat.connected && playerId != null && seat.playerId == playerId)
        }

    suspend fun startWerewolfMatch() {
        val started = mutex.withLock {
            if (game != GAME_WEREWOLF) return@withLock false
            val connected = seats.values.filter { it.connected }.map { it.id }
            if (!werewolf.startMatch(connected)) return@withLock false
            updateHostGameLocked()
            true
        }
        if (started) broadcastView()
    }

    suspend fun startWerewolfVote() {
        val started = mutex.withLock {
            if (game != GAME_WEREWOLF) return@withLock false
            if (!werewolf.startVote()) return@withLock false
            updateHostGameLocked()
            true
        }
        if (started) broadcastView()
    }

    suspend fun finishWerewolfVote() {
        val finished = mutex.withLock {
            if (game != GAME_WEREWOLF) return@withLock false
            if (!werewolf.finishVote()) return@withLock false
            updateHostGameLocked()
            true
        }
        if (finished) broadcastView()
    }

    suspend fun newWerewolfMatch() {
        val reset = mutex.withLock {
            if (game != GAME_WEREWOLF) return@withLock false
            if (werewolf.phase == WwPhase.LOBBY) return@withLock false
            werewolf.endMatch()
            scoredWwRound = 0
            updateHostGameLocked()
            true
        }
        if (reset) broadcastView()
    }

    suspend fun resetScoreboard() {
        val cleared = mutex.withLock {
            scoreboard.clear()
            scoreRevision += 1
            updateHostGameLocked()
            true
        }
        if (cleared) broadcastView()
    }

    /**
     * Removes a player. [byHostSeatId] is null when the connector calls this;
     * otherwise that seat must be the room host. Blocked during an active
     * round or match. Returns null on success or a player-facing message.
     */
    suspend fun kickSeat(targetSeatId: String, byHostSeatId: String? = null): String? {
        var error: String? = null
        var sessionToClose: DefaultWebSocketServerSession? = null
        val removed = mutex.withLock {
            val target = seats[targetSeatId]
            if (target == null) {
                error = "That player is not in the room."
                return@withLock false
            }
            if (byHostSeatId != null) {
                val caller = seats[byHostSeatId]
                if (caller == null || !caller.isHost) {
                    error = "Only the host can remove a player."
                    return@withLock false
                }
            }
            if (inActiveRoundLocked()) {
                error = "You cannot remove a player during a round."
                return@withLock false
            }
            sessionToClose = target.session
            val wasHost = target.isHost
            seats.remove(targetSeatId)
            guesses.remove(targetSeatId)
            if (game == GAME_LOVE_LETTER) loveLetter.removeSeat(targetSeatId)
            if (game == GAME_WEREWOLF) werewolf.removeSeat(targetSeatId)
            if (wasHost) promoteHostLocked()
            _players.value = connectedPlayersLocked()
            updateHostGameLocked()
            scheduleTurnTimerLocked()
            true
        }
        if (!removed) return error
        val session = sessionToClose
        if (session != null) {
            runCatching { sendError(session, null, "KICKED", "The host removed you from the room.") }
            runCatching { session.close(CloseReason(CloseReason.Codes.NORMAL, "kicked")) }
        }
        broadcastView()
        return null
    }

    private fun inActiveRoundLocked(): Boolean =
        (game == GAME_SECRET_NUMBER && roundState == "GUESSING") ||
            (game == GAME_LOVE_LETTER && loveLetter.phase == LlPhase.PLAYING) ||
            (game == GAME_WEREWOLF &&
                werewolf.phase != WwPhase.LOBBY &&
                werewolf.phase != WwPhase.REVEALED)

    /** Gives the host role to [seatId] and removes it from every other seat. */
    private fun claimHostLocked(seatId: String) {
        seats.values.forEach { it.isHost = it.id == seatId }
    }

    /** After the host leaves, the next connected seat (or first seat) becomes host. */
    private fun promoteHostLocked() {
        if (seats.values.any { it.isHost }) return
        val next = seats.values.firstOrNull { it.connected } ?: seats.values.firstOrNull()
        if (next != null) next.isHost = true
    }

    private fun upsertScoreboardNameLocked(playerId: String, name: String) {
        val entry = scoreboard[playerId]
        if (entry == null) {
            scoreboard[playerId] = ScoreEntry(playerId, name)
        } else {
            entry.name = name
        }
    }

    private fun addWinLocked(seatId: String, gameId: String) {
        val seat = seats[seatId] ?: return
        val entry = scoreboard.getOrPut(seat.playerId) { ScoreEntry(seat.playerId, seat.name) }
        entry.name = seat.name
        entry.wins[gameId] = (entry.wins[gameId] ?: 0) + 1
        scoreRevision += 1
    }

    private fun turnKeyLocked(): String? {
        if (game != GAME_LOVE_LETTER || loveLetter.phase != LlPhase.PLAYING) return null
        val seatId = loveLetter.turnSeatId ?: return null
        return "${loveLetter.roundNumber}:$seatId"
    }

    /** Resets the 60 second turn clock when a new turn starts and arms its timer. */
    private fun scheduleTurnTimerLocked() {
        val key = turnKeyLocked()
        if (key == null) {
            turnTimerJob?.cancel()
            turnTimerJob = null
            activeTurnKey = null
            turnDeadlineAtMs = null
            return
        }
        if (key != activeTurnKey) {
            activeTurnKey = key
            turnDeadlineAtMs = clock() + turnMillis
        }
        turnTimerJob?.cancel()
        turnTimerJob = null
        val scope = timerScope ?: return
        val deadline = turnDeadlineAtMs ?: (clock() + turnMillis).also { turnDeadlineAtMs = it }
        turnTimerJob = scope.launch {
            val wait = (deadline - clock()).coerceAtLeast(0L)
            if (wait > 0) delay(wait)
            autoPlayExpiredTurn(key)
        }
    }

    private suspend fun autoPlayExpiredTurn(key: String) {
        // This coroutine is the timer job; it finishes after this turn.
        turnTimerJob = null
        var changed = false
        mutex.withLock {
            if (turnKeyLocked() != key) return@withLock
            val seatId = loveLetter.turnSeatId ?: return@withLock
            val error = loveLetter.autoPlay(seatId, random)
            if (error != null) {
                // Never leave a turn stuck: try again after another full turn.
                turnDeadlineAtMs = clock() + turnMillis
            }
            updateHostGameLocked()
            scheduleTurnTimerLocked()
            changed = error == null
        }
        if (changed) broadcastView()
    }

    private fun computeWinner(): String? {
        val t = target ?: return null
        if (guesses.isEmpty()) return null
        return guesses.minByOrNull { (_, value) -> kotlin.math.abs(value - t) }?.key
    }

    private fun updateHostGameLocked() {
        // The host phone is not trusted with secrets during a round. It learns
        // the target, the guess values and the winner only after the reveal.
        val connected = seats.values.filter { it.connected }.map { it.id }
        werewolf.skipUnavailable(connected.toSet())
        if (werewolf.phase == WwPhase.LOBBY) werewolf.ensureDefaultDeck(connected.size)
        val revealed = roundState == "REVEALED"
        val publicLoveLetter = loveLetter.viewFor(null)
        val publicWerewolf = werewolf.viewFor(null)
        val llWinner = publicLoveLetter.matchWinnerSeatId
        if (llWinner == null) {
            scoredLlMatchWinner = null
        } else if (llWinner != scoredLlMatchWinner) {
            addWinLocked(llWinner, GAME_LOVE_LETTER)
            scoredLlMatchWinner = llWinner
        }
        if (publicWerewolf.phase == WwPhase.LOBBY) {
            scoredWwRound = 0
        } else if (publicWerewolf.phase == WwPhase.REVEALED && publicWerewolf.roundNumber != scoredWwRound) {
            publicWerewolf.winnerSeatIds.forEach { addWinLocked(it, GAME_WEREWOLF) }
            scoredWwRound = publicWerewolf.roundNumber
        }
        val hostSeat = seats.values.firstOrNull { it.isHost }
        val (phaseLabel, inPlay) = hostPhaseLocked()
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
            phaseLabel = phaseLabel,
            inPlay = inPlay,
            llPhase = publicLoveLetter.phase,
            llRoundNumber = publicLoveLetter.roundNumber,
            llTokenTarget = publicLoveLetter.tokenTarget,
            llTokens = publicLoveLetter.tokens,
            llRoundWinnerSeatIds = publicLoveLetter.roundWinnerSeatIds,
            llMatchWinnerSeatId = publicLoveLetter.matchWinnerSeatId,
            llActivePlayers = publicLoveLetter.activeSeatIds.mapNotNull { seatId ->
                seats[seatId]?.let { PlayerView(it.id, it.name, it.avatar) }
            },
            wwPhase = publicWerewolf.phase,
            wwRoundNumber = publicWerewolf.roundNumber,
            wwActivePlayers = publicWerewolf.activeSeatIds.mapNotNull { seatId ->
                seats[seatId]?.let { PlayerView(it.id, it.name, it.avatar) }
            },
            wwWinnerSeatIds = publicWerewolf.winnerSeatIds,
            hostSeatId = hostSeat?.id,
            hostName = hostSeat?.name,
            scoreRevision = scoreRevision,
        )
    }

    /** Short phase text and play state for the connector phone. It never includes secrets. */
    private fun hostPhaseLocked(): Pair<String, Boolean> = when (game) {
        GAME_LOVE_LETTER -> when (loveLetter.phase) {
            LlPhase.PLAYING -> "Round ${loveLetter.roundNumber} in play" to true
            LlPhase.ROUND_OVER -> "Round ${loveLetter.roundNumber} over" to false
            LlPhase.MATCH_OVER -> "Match over" to false
            else -> "Lobby" to false
        }
        GAME_WEREWOLF -> when (werewolf.phase) {
            WwPhase.NIGHT -> "Night" to true
            WwPhase.DISCUSSION -> "Discussion" to true
            WwPhase.VOTE -> "Vote" to true
            WwPhase.REVEALED -> "Revealed" to false
            else -> "Lobby" to false
        }
        GAME_SECRET_NUMBER -> when (roundState) {
            "GUESSING" -> "Guessing" to true
            "REVEALED" -> "Revealed" to false
            else -> "Lobby" to false
        }
        else -> "Lobby" to false
    }

    private fun connectedPlayersLocked(): List<PlayerView> =
        seats.values.filter { it.connected }.map { PlayerView(it.id, it.name, it.avatar) }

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
            games = GameCatalog.all,
            guessedSeatIds = guesses.keys.toList(),
            target = publicTarget,
            guesses = publicGuesses,
            winnerSeatId = if (roundState == "REVEALED") winnerSeatId else null,
            game = game,
            loveLetter = if (game == GAME_LOVE_LETTER) {
                val base = loveLetter.viewFor(viewerSeatId)
                val secondsLeft = if (loveLetter.phase == LlPhase.PLAYING) {
                    turnDeadlineAtMs?.let { deadline ->
                        ((deadline - clock() + 999) / 1000).coerceAtLeast(0).toInt()
                    }
                } else {
                    null
                }
                base.copy(
                    seatNames = base.activeSeatIds.associateWith { seats[it]?.name ?: "Player" },
                    turnSecondsLeft = secondsLeft,
                )
            } else {
                null
            },
            werewolf = if (game == GAME_WEREWOLF) {
                val base = werewolf.viewFor(viewerSeatId)
                val namedSeats = if (base.activeSeatIds.isEmpty()) {
                    connectedPlayersLocked().map { it.seatId }
                } else {
                    base.activeSeatIds
                }
                base.copy(
                    seatNames = namedSeats.associateWith { seats[it]?.name ?: "Player" },
                )
            } else {
                null
            },
            scoreboard = ScoreboardView(
                entries = scoreboard.values
                    .map { entry -> ScoreboardEntry(entry.playerId, entry.name, entry.wins.toMap()) }
                    .sortedWith(compareByDescending<ScoreboardEntry> { entry -> entry.wins.values.sum() }.thenBy { it.name.lowercase() }),
            ),
            youAreHost = viewerSeatId != null && seats[viewerSeatId]?.isHost == true,
        )
    }

    private suspend fun removeSeatPermanent(seatId: String, session: DefaultWebSocketServerSession) {
        val removed = mutex.withLock {
            val seat = seats[seatId]
            if (seat != null && seat.session === session) {
                val wasHost = seat.isHost
                seats.remove(seatId)
                guesses.remove(seatId)
                if (game == GAME_LOVE_LETTER) loveLetter.removeSeat(seatId)
                if (game == GAME_WEREWOLF) werewolf.removeSeat(seatId)
                if (wasHost) promoteHostLocked()
                _players.value = connectedPlayersLocked()
                scheduleTurnTimerLocked()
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
                scheduleTurnTimerLocked()
                updateHostGameLocked()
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

    /** An avatar id is a palette color and an emblem name, like "c3-tree". Anything else is ignored. */
    private fun sanitizeAvatar(raw: String?): String? =
        raw?.takeIf { AVATAR_PATTERN.matches(it) }

    private fun sanitizePlayerId(raw: String?): String? {
        if (raw == null || raw.length !in 8..64) return null
        if (!raw.all { it.isLetterOrDigit() || it == '-' || it == '_' }) return null
        return raw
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

    companion object {
        /** Palette color 0 to 7, then an emblem name. The web client owns the list of emblems. */
        private val AVATAR_PATTERN = Regex("^c[0-7]-[a-z]{2,12}$")
        const val DEFAULT_TURN_MILLIS = 60_000L
    }
}
