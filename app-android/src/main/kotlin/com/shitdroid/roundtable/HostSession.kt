package com.shitdroid.roundtable

import com.shitdroid.roundtable.protocol.GuessView
import com.shitdroid.roundtable.protocol.PlayerView

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface HostUiState {
    data object Idle : HostUiState

    data class Hosting(
        val roomId: String,
        val port: Int,
        val addresses: List<String>,
        val players: List<PlayerView>,
        val roundState: String = "LOBBY",
        val target: Int? = null,
        val guessedCount: Int = 0,
        val guesses: List<GuessView> = emptyList(),
        val winnerSeatId: String? = null,
        val game: String = "SECRET_NUMBER",
        val llPhase: String = "LOBBY",
        val llRoundNumber: Int = 0,
        val llTokenTarget: Int = 7,
        val llTokens: Map<String, Int> = emptyMap(),
        val llRoundWinnerSeatIds: List<String> = emptyList(),
        val llMatchWinnerSeatId: String? = null,
        val llActivePlayers: List<PlayerView> = emptyList(),
        val hostKey: String = "",
    ) : HostUiState

    data class Failed(val message: String) : HostUiState
}

object HostSession {
    private val _state = MutableStateFlow<HostUiState>(HostUiState.Idle)
    val state: StateFlow<HostUiState> = _state.asStateFlow()

    internal fun setState(value: HostUiState) {
        _state.value = value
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

    fun selectGame(game: String) { HostService.instance?.selectGame(game) }
    fun startRound() { HostService.instance?.startRound() }
    fun revealRound() { HostService.instance?.revealRound() }
    fun newRound() { HostService.instance?.newRound() }
    fun startLoveLetterMatch() { HostService.instance?.startLoveLetterMatch() }
    fun nextLoveLetterRound() { HostService.instance?.nextLoveLetterRound() }
    fun newLoveLetterMatch() { HostService.instance?.newLoveLetterMatch() }
    fun kickPlayer(seatId: String) { HostService.instance?.kickPlayer(seatId) }
}
