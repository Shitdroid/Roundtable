package com.shitdroid.roundtable.server

import com.shitdroid.roundtable.protocol.HealthResponse
import com.shitdroid.roundtable.protocol.MAX_SEATS
import com.shitdroid.roundtable.protocol.PROTOCOL_VERSION
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondRedirect
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import kotlinx.serialization.json.Json

/** Loads a bundled guest asset by relative path, for example "index.html" or "assets/index-abc.js". */
fun interface AssetLoader {
    fun load(path: String): ByteArray?
}

data class RoomConfig(
    val roomId: String,
    val maxSeats: Int = MAX_SEATS,
)

private const val MAX_FRAME_BYTES = 64L * 1024

/**
 * Single-room entry point, used by tests and older callers.
 */
fun Application.roundtableModule(
    config: RoomConfig,
    assets: AssetLoader? = null,
    hub: RoomHub = RoomHub(config.roomId, config.maxSeats),
) {
    roundtableModule(RoomRegistry(listOf(hub)), assets)
}

/**
 * Multi-room Ktor module: serves the bundled guest app, a health route, one
 * join route per room and a WebSocket per room. The same Ktor server can hold
 * several rooms at once; a room can be added or removed while it runs.
 */
fun Application.roundtableModule(
    registry: RoomRegistry,
    assets: AssetLoader? = null,
) {
    install(WebSockets) {
        maxFrameSize = MAX_FRAME_BYTES
        pingPeriodMillis = 15_000
        timeoutMillis = 30_000
    }
    install(ContentNegotiation) {
        json(
            Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
            },
        )
    }

    routing {
        get("/health") {
            val first = registry.first()
            call.respond(
                HealthResponse(
                    status = "ok",
                    protocol = PROTOCOL_VERSION,
                    roomId = first?.roomId ?: "",
                    rooms = registry.size,
                ),
            )
        }

        get("/") {
            val openRooms = registry.all()
            when {
                openRooms.size == 1 -> call.respondRedirect("/r/${openRooms.first().roomId}")
                openRooms.size > 1 -> {
                    val links = openRooms.joinToString("") { hub ->
                        val id = escapeHtml(hub.roomId)
                        "<li><a href=\"/r/$id\">Room $id</a></li>"
                    }
                    call.response.header(HttpHeaders.CacheControl, "no-store")
                    call.respondText(
                        "<!doctype html><meta charset=\"utf-8\"><title>Roundtable rooms</title>" +
                            "<p>Choose a room:</p><ul>$links</ul>",
                        ContentType.Text.Html,
                    )
                }
                else -> call.respondText(
                    "<!doctype html><meta charset=\"utf-8\"><title>No open rooms</title>" +
                        "<p>No Roundtable rooms are open on this phone.</p>",
                    ContentType.Text.Html,
                    HttpStatusCode.NotFound,
                )
            }
        }

        get("/r/{roomId}") {
            val hub = registry.find(call.parameters["roomId"])
            if (hub == null) {
                call.respondText(
                    "<!doctype html><meta charset=\"utf-8\"><title>Room not found</title>" +
                        "<p>This room is not hosted here.</p>",
                    ContentType.Text.Html,
                    HttpStatusCode.NotFound,
                )
            } else {
                call.serveIndex(assets)
            }
        }

        // QR code for the guest join link, built from the address the host browser used.
        get("/qr/{roomId}") {
            val hub = registry.find(call.parameters["roomId"])
            if (hub == null) {
                call.respond(HttpStatusCode.NotFound)
                return@get
            }
            val host = call.request.headers[HttpHeaders.Host]?.trim().orEmpty()
            if (host.isEmpty() || !host.all { it.isLetterOrDigit() || it in ".-:[]" }) {
                call.respond(HttpStatusCode.BadRequest)
                return@get
            }
            val png = qrPngBytes("http://$host/r/${hub.roomId}")
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.response.header("X-Content-Type-Options", "nosniff")
            call.respondBytes(png, ContentType.Image.PNG, HttpStatusCode.OK)
        }

        get("/assets/{path...}") {
            val path = call.parameters.getAll("path")?.joinToString("/").orEmpty()
            if (!isSafeAssetPath(path)) {
                call.respond(HttpStatusCode.NotFound)
                return@get
            }
            val bytes = assets?.load("assets/$path")
            if (bytes == null) {
                call.respond(HttpStatusCode.NotFound)
                return@get
            }
            call.response.header(HttpHeaders.CacheControl, "public, max-age=31536000, immutable")
            call.response.header("X-Content-Type-Options", "nosniff")
            call.respondBytes(bytes, contentTypeFor(path), HttpStatusCode.OK)
        }

        // Favicon, web manifest and install icons live at the site root.
        get("/{fileName}") {
            val fileName = call.parameters["fileName"].orEmpty()
            if (!isSafeAssetPath(fileName) || fileName.contains('/')) {
                call.respond(HttpStatusCode.NotFound)
                return@get
            }
            val bytes = assets?.load(fileName)
            if (bytes == null) {
                call.respond(HttpStatusCode.NotFound)
                return@get
            }
            call.response.header(HttpHeaders.CacheControl, "public, max-age=3600")
            call.response.header("X-Content-Type-Options", "nosniff")
            call.respondBytes(bytes, contentTypeFor(fileName), HttpStatusCode.OK)
        }

        // Every room has its own socket. The room id is in the path.
        webSocket("/ws/{roomId}") {
            val hub = registry.find(call.parameters["roomId"])
            if (hub == null) {
                call.respond(HttpStatusCode.NotFound)
                return@webSocket
            }
            hub.handle(this, call)
        }

        // Legacy single-room socket, kept for older clients and tests.
        webSocket("/ws") {
            val hub = registry.first()
            if (hub == null || registry.size != 1) {
                call.respond(HttpStatusCode.NotFound)
                return@webSocket
            }
            hub.handle(this, call)
        }
    }
}

private fun escapeHtml(value: String): String = value
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")

private suspend fun ApplicationCall.serveIndex(assets: AssetLoader?) {
    val bytes = assets?.load("index.html")
    if (bytes == null) {
        respondText(
            "Web client is not bundled in this build. Build web-client and rebuild the app.",
            ContentType.Text.Plain,
            HttpStatusCode.ServiceUnavailable,
        )
        return
    }
    response.header(HttpHeaders.CacheControl, "no-store")
    response.header("X-Content-Type-Options", "nosniff")
    response.header("Referrer-Policy", "no-referrer")
    // Guest page loads only same-origin assets and the same-origin WebSocket.
    response.header(
        "Content-Security-Policy",
        "default-src 'self'; connect-src 'self' ws: wss:; img-src 'self' data:; " +
            "style-src 'self'; script-src 'self'; object-src 'none'; base-uri 'none'; frame-ancestors 'none'",
    )
    respondBytes(bytes, ContentType.Text.Html, HttpStatusCode.OK)
}

private fun isSafeAssetPath(path: String): Boolean {
    if (path.isBlank()) return false
    if (path.startsWith("/") || path.contains("..") || path.contains('\\') || path.contains('\u0000')) return false
    return path.all { it.isLetterOrDigit() || it in "-_./" }
}

private fun contentTypeFor(path: String): ContentType = when (path.substringAfterLast('.', "").lowercase()) {
    "html" -> ContentType.Text.Html
    "js", "mjs" -> ContentType.parse("text/javascript; charset=utf-8")
    "css" -> ContentType.parse("text/css; charset=utf-8")
    "json", "map" -> ContentType.Application.Json
    "svg" -> ContentType.parse("image/svg+xml")
    "png" -> ContentType.Image.PNG
    "jpg", "jpeg" -> ContentType.Image.JPEG
    "ico" -> ContentType.parse("image/x-icon")
    "woff2" -> ContentType.parse("font/woff2")
    "webmanifest" -> ContentType.parse("application/manifest+json")
    "txt" -> ContentType.Text.Plain
    else -> ContentType.Application.OctetStream
}
