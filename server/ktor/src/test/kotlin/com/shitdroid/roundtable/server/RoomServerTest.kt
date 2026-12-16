package com.shitdroid.roundtable.server

import com.shitdroid.roundtable.protocol.ClientMessage
import com.shitdroid.roundtable.protocol.GAME_LOVE_LETTER
import com.shitdroid.roundtable.protocol.GAME_SECRET_NUMBER
import com.shitdroid.roundtable.protocol.JoinPayload
import com.shitdroid.roundtable.protocol.MessageType
import com.shitdroid.roundtable.protocol.PROTOCOL_VERSION
import com.shitdroid.roundtable.protocol.ServerMessage
import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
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
    ): Frame.Text = Frame.Text(
        json.encodeToString(
            ClientMessage.serializer(),
            ClientMessage(
                type = MessageType.JOIN,
                requestId = requestId,
                join = JoinPayload(name = name, roomId = roomId, token = token),
            ),
        ),
    )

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
