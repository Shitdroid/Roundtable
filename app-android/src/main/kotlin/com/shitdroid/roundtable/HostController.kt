package com.shitdroid.roundtable

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shitdroid.roundtable.protocol.DEFAULT_PORT
import com.shitdroid.roundtable.protocol.PlayerView
import com.shitdroid.roundtable.server.RoomConfig
import com.shitdroid.roundtable.server.RoomHub
import com.shitdroid.roundtable.server.roundtableModule
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import java.security.SecureRandom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

sealed interface HostUiState {
    data object Idle : HostUiState

    data class Hosting(
        val roomId: String,
        val port: Int,
        val addresses: List<String>,
        val players: List<PlayerView>,
    ) : HostUiState

    data class Failed(val message: String) : HostUiState
}

/** Owns the embedded Ktor server for the lifetime of one hosting session. */
class HostController(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: EmbeddedServer<*, *>? = null
    private var playersJob: Job? = null

    var state by mutableStateOf<HostUiState>(HostUiState.Idle)
        private set

    fun start() {
        if (state is HostUiState.Hosting) return
        val roomId = randomRoomId()
        val hub = RoomHub(roomId)
        state = HostUiState.Hosting(
            roomId = roomId,
            port = DEFAULT_PORT,
            addresses = NetworkUtils.localIpv4Addresses(),
            players = emptyList(),
        )
        playersJob = scope.launch {
            hub.players.collect { players ->
                val current = state
                if (current is HostUiState.Hosting) {
                    state = current.copy(players = players)
                }
            }
        }
        scope.launch {
            try {
                val started = embeddedServer(CIO, port = DEFAULT_PORT, host = "0.0.0.0") {
                    roundtableModule(
                        config = RoomConfig(roomId = roomId),
                        assets = AndroidAssetLoader(appContext),
                        hub = hub,
                    )
                }.start(wait = false)
                server = started
            } catch (error: Exception) {
                state = HostUiState.Failed(error.message ?: "Could not start the host server.")
            }
        }
    }

    fun stop() {
        playersJob?.cancel()
        playersJob = null
        val current = server
        server = null
        if (current != null) {
            scope.launch {
                runCatching { current.stop(500, 1500) }
            }
        }
        state = HostUiState.Idle
    }

    fun refreshAddresses() {
        val current = state
        if (current is HostUiState.Hosting) {
            state = current.copy(addresses = NetworkUtils.localIpv4Addresses())
        }
    }

    fun close() {
        val current = server
        server = null
        if (current != null) {
            CoroutineScope(Dispatchers.IO).launch { runCatching { current.stop(200, 800) } }
        }
        scope.cancel()
    }

    private fun randomRoomId(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val random = SecureRandom()
        return buildString {
            repeat(4) { append(alphabet[random.nextInt(alphabet.length)]) }
        }
    }
}
