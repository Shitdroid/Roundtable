package com.shitdroid.roundtable.server

import com.shitdroid.roundtable.protocol.ClientMessage
import com.shitdroid.roundtable.protocol.GAME_LOVE_LETTER
import com.shitdroid.roundtable.protocol.GAME_SECRET_NUMBER
import com.shitdroid.roundtable.protocol.HostAction
import com.shitdroid.roundtable.protocol.HostActionPayload
import com.shitdroid.roundtable.protocol.JoinPayload
import com.shitdroid.roundtable.protocol.MessageType
import com.shitdroid.roundtable.protocol.PROTOCOL_VERSION
import com.shitdroid.roundtable.protocol.ServerMessage
import com.shitdroid.roundtable.protocol.ViewPayload
import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json

class RoomServerTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val room = RoomConfig("R7K4")

    private val assets = AssetLoader { path ->
        when (path) {
            "index.html" -> "<!doctype html><title>Roundtable guest</title>".toByteArray()
            "assets/app-123.js" -> "console.log('roundtable')".toByteArray()
            else -> null
        }
    }

    @Test
    fun healthReportsStatusAndProtocol() = testApplication {
        application { roundtableModule(room, assets) }

        val response = client.get("/health")
        assertEquals(HttpStatusCode.OK, response.status)
        val body = response.bodyAsText()
        assertTrue(body.contains("\"status\":\"ok\""), body)
        assertTrue(body.contains("\"protocol\":$PROTOCOL_VERSION"), body)
        assertTrue(body.contains("\"roomId\":\"R7K4\""), body)
    }

    @Test
    fun joinRouteServesBundledIndexAndAssets() = testApplication {
        application { roundtableModule(room, assets) }

        val page = client.get("/r/r7k4")
        assertEquals(HttpStatusCode.OK, page.status)
        assertEquals(ContentType.Text.Html, page.contentType()?.withoutParameters())
        assertTrue(page.bodyAsText().contains("Roundtable guest"))
        assertNotNull(page.headers["Content-Security-Policy"])

        val script = client.get("/assets/app-123.js")
        assertEquals(HttpStatusCode.OK, script.status)
        assertTrue(script.bodyAsText().contains("roundtable"))

        val missing = client.get("/assets/missing.js")
        assertEquals(HttpStatusCode.NotFound, missing.status)

        val wrongRoom = client.get("/r/ZZZZ")
        assertEquals(HttpStatusCode.NotFound, wrongRoom.status)

        // One host has one room, so the bare host address opens that room.
        val root = client.get("/")
        assertEquals(HttpStatusCode.OK, root.status)
        assertTrue(root.bodyAsText().contains("Roundtable guest"))
    }

    @Test
    fun newestConnectionWithSameTokenTakesOverSeat() = testApplication {
        application { roundtableModule(room, assets) }
        val wsClient = createClient { install(WebSockets) }

        wsClient.webSocket("/ws") {
            val firstSession = this
            send(joinMessage("Maya", requestId = "j1"))
            val firstJoined = receiveServerMessage()
            assertEquals(MessageType.JOINED, firstJoined.type)
            val token = assertNotNull(firstJoined.joined?.token)
            assertEquals(MessageType.VIEW, receiveServerMessage().type)

            wsClient.webSocket("/ws") {
                send(joinMessage("Maya", requestId = "j2", token = token))

                val secondJoined = receiveServerMessage()
                assertEquals(MessageType.JOINED, secondJoined.type)
                assertEquals("s1", secondJoined.joined?.seatId)

                val secondView = receiveServerMessage()
                assertEquals(MessageType.VIEW, secondView.type)
                assertEquals(listOf("Maya"), secondView.view?.players?.map { it.name })

                val replaced = firstSession.receiveServerMessage()
                assertEquals(MessageType.ERROR, replaced.type)
                assertEquals("SEAT_REPLACED", replaced.error?.code)
            }
        }
    }

    @Test
    fun joinFlowBroadcastsLobbyViewToEveryGuest() = testApplication {
        application { roundtableModule(room, assets) }
        val wsClient = createClient { install(WebSockets) }

        wsClient.webSocket("/ws") {
            send(joinMessage("Maya", requestId = "j1"))

            val joined = receiveServerMessage()
            assertEquals(MessageType.JOINED, joined.type)
            assertEquals("s1", joined.joined?.seatId)
            assertEquals("Maya", joined.joined?.displayName)

            val firstView = receiveServerMessage()
            assertEquals(MessageType.VIEW, firstView.type)
            assertEquals(listOf("Maya"), firstView.view?.players?.map { it.name })
            assertEquals("LOBBY", firstView.view?.phase)

            // Second guest joins from another socket while the first stays open.
            wsClient.webSocket("/ws") {
                send(joinMessage("Ari", requestId = "j2"))

                val secondJoined = receiveServerMessage()
                assertEquals(MessageType.JOINED, secondJoined.type)
                assertEquals("s2", secondJoined.joined?.seatId)

                val secondView = receiveServerMessage()
                assertEquals(MessageType.VIEW, secondView.type)
                assertEquals(listOf("Maya", "Ari"), secondView.view?.players?.map { it.name })
            }

            // First guest receives the updated roster after the second guest joins.
            val rosterUpdate = receiveServerMessage()
            assertEquals(MessageType.VIEW, rosterUpdate.type)
            assertEquals(listOf("Maya", "Ari"), rosterUpdate.view?.players?.map { it.name })
        }
    }

    @Test
    fun invalidInputGetsAnErrorAndKeepsTheConnection() = testApplication {
        application { roundtableModule(room, assets) }
        val wsClient = createClient { install(WebSockets) }

        wsClient.webSocket("/ws") {
            send(joinMessage("Maya", roomId = "ZZZZ", requestId = "bad-room"))
            val roomError = receiveServerMessage()
            assertEquals(MessageType.ERROR, roomError.type)
            assertEquals("ROOM_NOT_FOUND", roomError.error?.code)
            assertEquals("bad-room", roomError.requestId)

            send(joinMessage("   ", requestId = "bad-name"))
            val nameError = receiveServerMessage()
            assertEquals(MessageType.ERROR, nameError.type)
            assertEquals("BAD_NAME", nameError.error?.code)

            send(
                Frame.Text(
                    json.encodeToString(
                        ClientMessage.serializer(),
                        ClientMessage(type = MessageType.HEARTBEAT),
                    ),
                ),
            )
            val view = receiveServerMessage()
            assertEquals(MessageType.VIEW, view.type)
            assertEquals(emptyList(), view.view?.players)
        }
    }

    @Test
    fun loveLetterHandsArePerSeatAndReconnectRestoresTheSameHand() = testApplication {
        val hub = RoomHub(room.roomId)
        application { roundtableModule(room, assets, hub = hub) }
        val wsClient = createClient { install(WebSockets) }

        wsClient.webSocket("/ws") {
            val mayaSession = this
            send(joinMessage("Maya", requestId = "m1"))
            val mayaJoined = receiveServerMessage()
            assertEquals(MessageType.JOINED, mayaJoined.type)
            val mayaToken = assertNotNull(mayaJoined.joined?.token)
            assertEquals(MessageType.VIEW, receiveServerMessage().type)

            wsClient.webSocket("/ws") {
                send(joinMessage("Ari", requestId = "a1"))
                assertEquals(MessageType.JOINED, receiveServerMessage().type)
                val ariLobby = receiveServerMessage()
                assertEquals(MessageType.VIEW, ariLobby.type)
                assertEquals(GAME_SECRET_NUMBER, ariLobby.view?.game)
                // Maya also receives the roster update on her own socket.
                assertEquals(MessageType.VIEW, mayaSession.receiveServerMessage().type)

                hub.selectGame(GAME_LOVE_LETTER)
                val mayaSwitched = mayaSession.receiveServerMessage()
                val ariSwitched = receiveServerMessage()
                assertEquals(GAME_LOVE_LETTER, mayaSwitched.view?.game)
                assertEquals(GAME_LOVE_LETTER, ariSwitched.view?.game)
                assertEquals("LOBBY", ariSwitched.view?.loveLetter?.phase)

                hub.startLoveLetterMatch()
                val mayaMatch = mayaSession.receiveServerMessage()
                val ariMatch = receiveServerMessage()
                val mayaLove = assertNotNull(mayaMatch.view?.loveLetter)
                val ariLove = assertNotNull(ariMatch.view?.loveLetter)
                assertEquals("PLAYING", mayaLove.phase)
                assertEquals(listOf("s1", "s2"), mayaLove.activeSeatIds)
                // Maya starts, so she has drawn her second card. Ari waits with one card.
                assertEquals(2, mayaLove.hand.size)
                assertEquals(1, ariLove.hand.size)
                assertEquals(mapOf("s1" to "Maya", "s2" to "Ari"), mayaLove.seatNames)
                // The host view has no secret card data.
                val host = hub.hostGame.value
                assertEquals(GAME_LOVE_LETTER, host.game)
                assertEquals("PLAYING", host.llPhase)
                assertEquals(listOf("s1", "s2"), host.llActivePlayers.map { it.seatId })

                // Reconnect by token in a new tab: same seat and same private hand.
                wsClient.webSocket("/ws") {
                    send(joinMessage("Maya", requestId = "m2", token = mayaToken))
                    val rejoined = receiveServerMessage()
                    assertEquals(MessageType.JOINED, rejoined.type)
                    assertEquals("s1", rejoined.joined?.seatId)
                    val reView = receiveServerMessage()
                    assertEquals(MessageType.VIEW, reView.type)
                    assertEquals(mayaLove.hand, reView.view?.loveLetter?.hand)
                }

                val replaced = mayaSession.receiveServerMessage()
                assertEquals(MessageType.ERROR, replaced.type)
                assertEquals("SEAT_REPLACED", replaced.error?.code)
                // Ari gets the roster update when the new tab takes over.
                val ariAfterTakeover = receiveServerMessage()
                assertEquals(MessageType.VIEW, ariAfterTakeover.type)
                assertEquals(ariLove.hand, ariAfterTakeover.view?.loveLetter?.hand)
            }
        }
    }

    @Test
    fun turnTimerAutoPlaysARandomMoveAfterTheDeadline() = testApplication {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val hub = RoomHub(room.roomId, turnMillis = 250, timerScope = scope)
            application { roundtableModule(room, assets, hub = hub) }
            val wsClient = createClient { install(WebSockets) }

            wsClient.webSocket("/ws") {
                val maya = this
                send(joinMessage("Maya", requestId = "m1"))
                maya.awaitView { it.players.size == 1 }

                wsClient.webSocket("/ws") {
                    send(joinMessage("Ari", requestId = "a1"))
                    awaitView { it.players.size == 2 }
                    maya.awaitView { it.players.size == 2 }

                    hub.selectGame(GAME_LOVE_LETTER)
                    awaitView { it.game == GAME_LOVE_LETTER }
                    maya.awaitView { it.game == GAME_LOVE_LETTER }

                    hub.startLoveLetterMatch()
                    val started = awaitView { it.loveLetter?.phase == "PLAYING" }
                    val firstTurn = assertNotNull(started.loveLetter?.turnSeatId)
                    val seconds = started.loveLetter?.turnSecondsLeft
                    assertNotNull(seconds)
                    assertTrue(seconds in 0..1, "seconds=$seconds")

                    val moved = awaitView { view ->
                        val ll = view.loveLetter ?: return@awaitView false
                        ll.lastPlay != null && (ll.phase != "PLAYING" || ll.turnSeatId != firstTurn)
                    }
                    assertNotNull(moved.loveLetter?.lastPlay)
                }
            }
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun hostBrowserCanKickAndKickIsBlockedDuringARound() = testApplication {
        val hub = RoomHub(room.roomId)
        application { roundtableModule(room, assets, hub = hub) }
        val wsClient = createClient { install(WebSockets) }

        wsClient.webSocket("/ws") {
            val host = this
            send(joinMessage("Host", requestId = "h1", hostKey = hub.hostKey))
            val hostJoined = receiveServerMessage()
            assertEquals(MessageType.JOINED, hostJoined.type)
            val hostSeat = assertNotNull(hostJoined.joined?.seatId)
            assertTrue(host.awaitView { it.players.size == 1 }.youAreHost)

            wsClient.webSocket("/ws") {
                val guest = this
                send(joinMessage("Ari", requestId = "a1"))
                val guestJoined = receiveServerMessage()
                assertEquals(MessageType.JOINED, guestJoined.type)
                val guestSeat = assertNotNull(guestJoined.joined?.seatId)
                val guestView = guest.awaitView { it.players.size == 2 }
                assertTrue(!guestView.youAreHost)
                host.awaitView { it.players.size == 2 }

                // A guest cannot kick.
                guest.send(kickMessage(hostSeat))
                val notHost = guest.awaitError("CANNOT_KICK")
                assertTrue(notHost.error?.message?.contains("Only the host") == true)

                // The host browser can kick in the lobby.
                guest.send(kickMessage(guestSeat))
                val selfKick = guest.awaitError("BAD_KICK")
                assertTrue(selfKick.error?.message?.contains("yourself") == true)

                // Start a Love Letter round: kick is blocked while a round is in play.
                hub.selectGame(GAME_LOVE_LETTER)
                guest.awaitView { it.game == GAME_LOVE_LETTER }
                host.awaitView { it.game == GAME_LOVE_LETTER }
                hub.startLoveLetterMatch()
                guest.awaitView { it.loveLetter?.phase == "PLAYING" }
                host.awaitView { it.loveLetter?.phase == "PLAYING" }

                host.send(kickMessage(guestSeat))
                val blocked = host.awaitError("CANNOT_KICK")
                assertTrue(blocked.error?.message?.contains("during a round") == true)

                // Back to the lobby, then the host can kick the guest.
                hub.newLoveLetterMatch()
                host.awaitView { it.loveLetter?.phase == "LOBBY" }
                host.send(kickMessage(guestSeat))
                val kicked = guest.awaitError("KICKED")
                assertEquals("KICKED", kicked.error?.code)
                val after = host.awaitView { it.players.size == 1 }
                assertEquals(listOf("Host"), after.players.map { it.name })
            }
        }
    }

    @Test
    fun qrRouteReturnsAPngForTheRoomLink() = testApplication {
        application { roundtableModule(room, assets) }
        val response = client.get("/qr/R7K4") {
            header(HttpHeaders.Host, "192.168.1.5:8080")
        }
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(ContentType.Image.PNG, response.contentType()?.withoutParameters())
        val bytes = response.readRawBytes()
        assertTrue(bytes.size > 100, "size=${bytes.size}")
        assertEquals(0x89.toByte(), bytes[0])
        assertEquals('P'.code.toByte(), bytes[1])

        assertEquals(HttpStatusCode.NotFound, client.get("/qr/ZZZZ").status)
    }

    @Test
    fun hostBrowserRunsHostActionsAndGuestsCannot() = testApplication {
        val hub = RoomHub(room.roomId)
        application { roundtableModule(room, assets, hub = hub) }
        val wsClient = createClient { install(WebSockets) }

        wsClient.webSocket("/ws") {
            val host = this
            send(joinMessage("Host", requestId = "h1", hostKey = hub.hostKey))
            val hostJoined = receiveServerMessage()
            assertEquals(MessageType.JOINED, hostJoined.type)
            host.awaitView { it.players.size == 1 && it.youAreHost }

            wsClient.webSocket("/ws") {
                val guest = this
                send(joinMessage("Ari", requestId = "a1"))
                assertEquals(MessageType.JOINED, receiveServerMessage().type)
                val guestView = guest.awaitView { it.players.size == 2 }
                assertTrue(!guestView.youAreHost)
                host.awaitView { it.players.size == 2 }

                // A guest cannot use host actions.
                guest.send(hostActionMessage(HostAction.START_ROUND))
                guest.awaitError("CANNOT_HOST_ACTION")

                // The host browser picks Love Letter and runs a match.
                host.send(hostActionMessage(HostAction.SELECT_GAME, GAME_LOVE_LETTER))
                assertEquals(GAME_LOVE_LETTER, host.awaitView { it.game == GAME_LOVE_LETTER }.game)
                guest.awaitView { it.game == GAME_LOVE_LETTER }

                host.send(hostActionMessage(HostAction.START_LL_MATCH))
                host.awaitView { it.loveLetter?.phase == "PLAYING" }
                guest.awaitView { it.loveLetter?.phase == "PLAYING" }

                host.send(hostActionMessage(HostAction.NEW_LL_MATCH))
                host.awaitView { it.loveLetter?.phase == "LOBBY" }
                guest.awaitView { it.loveLetter?.phase == "LOBBY" }

                // Switch to Secret Number and run one round.
                host.send(hostActionMessage(HostAction.SELECT_GAME, GAME_SECRET_NUMBER))
                host.awaitView { it.game == GAME_SECRET_NUMBER }
                guest.awaitView { it.game == GAME_SECRET_NUMBER }

                host.send(hostActionMessage(HostAction.START_ROUND))
                host.awaitView { it.roundState == "GUESSING" }
                guest.awaitView { it.roundState == "GUESSING" }

                host.send(hostActionMessage(HostAction.REVEAL_ROUND))
                host.awaitView { it.roundState == "REVEALED" }
                guest.awaitView { it.roundState == "REVEALED" }

                host.send(hostActionMessage(HostAction.NEW_ROUND))
                val lobby = host.awaitView { it.roundState == "LOBBY" }
                assertEquals("LOBBY", lobby.roundState)
                guest.awaitView { it.roundState == "LOBBY" }

                host.send(hostActionMessage("NOT_A_REAL_ACTION"))
                host.awaitError("BAD_ACTION")
            }
        }
    }

    @Test
    fun foreignBrowserOriginIsRejected() = testApplication {
        application { roundtableModule(room, assets) }
        val wsClient = createClient { install(WebSockets) }

        wsClient.webSocket(
            urlString = "/ws",
            request = {
                header(HttpHeaders.Origin, "http://evil.example")
                header(HttpHeaders.Host, "192.168.1.5:8080")
            },
        ) {
            send(joinMessage("Maya", requestId = "j1"))
            val response = receiveServerMessage()
            assertEquals(MessageType.ERROR, response.type)
            assertEquals("FORBIDDEN_ORIGIN", response.error?.code)
        }
    }

    private fun joinMessage(
        name: String,
        roomId: String = room.roomId,
        requestId: String = "j1",
        token: String? = null,
        hostKey: String? = null,
    ): Frame.Text = Frame.Text(
        json.encodeToString(
            ClientMessage.serializer(),
            ClientMessage(
                type = MessageType.JOIN,
                requestId = requestId,
                join = JoinPayload(name = name, roomId = roomId, token = token, hostKey = hostKey),
            ),
        ),
    )

    private fun hostActionMessage(action: String, game: String? = null): Frame.Text = Frame.Text(
        json.encodeToString(
            ClientMessage.serializer(),
            ClientMessage(type = MessageType.HOST_ACTION, hostAction = HostActionPayload(action, game)),
        ),
    )

    private fun kickMessage(seatId: String): Frame.Text = Frame.Text(
        json.encodeToString(
            ClientMessage.serializer(),
            ClientMessage(type = MessageType.KICK, kick = com.shitdroid.roundtable.protocol.KickPayload(seatId)),
        ),
    )

    private suspend fun io.ktor.client.plugins.websocket.DefaultClientWebSocketSession.awaitView(
        predicate: (ViewPayload) -> Boolean,
    ): ViewPayload = withTimeout(5_000) {
        while (true) {
            val frame = incoming.receive()
            if (frame is Frame.Text) {
                val message = json.decodeFromString(ServerMessage.serializer(), frame.readText())
                val view = message.view
                if (message.type == MessageType.VIEW && view != null && predicate(view)) {
                    return@withTimeout view
                }
            }
        }
        @Suppress("UNREACHABLE_CODE")
        error("unreachable")
    }

    private suspend fun io.ktor.client.plugins.websocket.DefaultClientWebSocketSession.awaitError(
        code: String,
    ): ServerMessage = withTimeout(5_000) {
        while (true) {
            val frame = incoming.receive()
            if (frame is Frame.Text) {
                val message = json.decodeFromString(ServerMessage.serializer(), frame.readText())
                if (message.type == MessageType.ERROR && message.error?.code == code) {
                    return@withTimeout message
                }
            }
        }
        @Suppress("UNREACHABLE_CODE")
        error("unreachable")
    }

    private suspend fun io.ktor.client.plugins.websocket.DefaultClientWebSocketSession.receiveServerMessage(): ServerMessage =
        withTimeout(5_000) {
            while (true) {
                val frame = incoming.receive()
                if (frame is Frame.Text) {
                    return@withTimeout json.decodeFromString(ServerMessage.serializer(), frame.readText())
                }
            }
            @Suppress("UNREACHABLE_CODE")
            error("unreachable")
        }
}
