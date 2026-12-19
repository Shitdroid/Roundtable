package com.shitdroid.roundtable

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import com.shitdroid.roundtable.protocol.GAME_SECRET_NUMBER
import com.shitdroid.roundtable.protocol.PlayerView
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One open room shown on the connector screen. Public data only; no secrets. */
data class HostRoom(
    val roomId: String,
    val players: List<PlayerView> = emptyList(),
    val hostName: String? = null,
    val game: String = GAME_SECRET_NUMBER,
    val phaseLabel: String = "Lobby",
    val inPlay: Boolean = false,
    val hostKey: String = "",
)

sealed interface HostUiState {
    data object Idle : HostUiState

    data class Hosting(
        val port: Int,
        val addresses: List<String>,
        val rooms: List<HostRoom> = emptyList(),
    ) : HostUiState

    data class Failed(val message: String) : HostUiState
}

object HostSession {
    private val _state = MutableStateFlow<HostUiState>(HostUiState.Idle)
    val state: StateFlow<HostUiState> = _state.asStateFlow()

    internal fun setState(value: HostUiState) {
        _state.value = value
    }

    internal fun updateRooms(rooms: List<HostRoom>) {
        val current = _state.value
        if (current is HostUiState.Hosting) {
            _state.value = current.copy(rooms = rooms)
        }
    }

    fun start(context: Context) {
        val intent = Intent(context, HostService::class.java).setAction(HostService.ACTION_START)
        context.startForegroundService(intent)
    }

    fun stop(context: Context) {
        val intent = Intent(context, HostService::class.java).setAction(HostService.ACTION_STOP)
        context.startService(intent)
    }

    fun refreshAddresses() {
        val current = _state.value
        if (current is HostUiState.Hosting) {
            _state.value = current.copy(addresses = NetworkUtils.localIpv4Addresses())
        }
    }

    fun createRoom() {
        HostService.instance?.createRoom()
    }

    fun closeRoom(roomId: String) {
        HostService.instance?.closeRoom(roomId)
    }
}
