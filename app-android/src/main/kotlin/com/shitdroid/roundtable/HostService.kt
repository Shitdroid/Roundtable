package com.shitdroid.roundtable

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager

import com.shitdroid.roundtable.protocol.DEFAULT_PORT
import com.shitdroid.roundtable.protocol.PlayerView
import com.shitdroid.roundtable.server.RoomConfig
import com.shitdroid.roundtable.server.RoomHub
import com.shitdroid.roundtable.server.RoomSnapshot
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
import kotlinx.serialization.json.Json

class HostService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: EmbeddedServer<*, *>? = null
    private var playersJob: Job? = null
    private var gameJob: Job? = null
    private var hub: RoomHub? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startHosting()
            ACTION_STOP -> {
                stopHosting()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                // Restarted by the system after a crash: reopen the last room.
                startHosting()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        instance = null
        stopHosting()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    fun selectGame(game: String) {
        val currentHub = hub ?: return
        scope.launch { currentHub.selectGame(game) }
    }

    fun startRound() {
        val currentHub = hub ?: return
        scope.launch { currentHub.startRound() }
    }

    fun revealRound() {
        val currentHub = hub ?: return
        scope.launch { currentHub.revealRound() }
    }

    fun newRound() {
        val currentHub = hub ?: return
        scope.launch { currentHub.newRound() }
    }

    fun startLoveLetterMatch() {
        val currentHub = hub ?: return
        scope.launch { currentHub.startLoveLetterMatch() }
    }

    fun nextLoveLetterRound() {
        val currentHub = hub ?: return
        scope.launch { currentHub.nextLoveLetterRound() }
    }

    fun newLoveLetterMatch() {
        val currentHub = hub ?: return
        scope.launch { currentHub.newLoveLetterMatch() }
    }

    fun kickPlayer(seatId: String) {
        val currentHub = hub ?: return
        scope.launch { currentHub.kickSeat(seatId) }
    }

    private fun startHosting() {
        if (server != null || hub != null) return
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val roomId = prefs.getString(KEY_LAST_ROOM, null) ?: randomRoomId()
        prefs.edit().putString(KEY_LAST_ROOM, roomId).apply()
        val snapshotJson = prefs.getString(KEY_SNAPSHOT, null)
        val snapshot = snapshotJson?.let { raw ->
            runCatching { Json.decodeFromString(RoomSnapshot.serializer(), raw) }.getOrNull()
        }?.takeIf { it.roomId == roomId }
        val newHub = RoomHub(roomId, snapshot = snapshot, timerScope = scope)
        hub = newHub
        val addresses = NetworkUtils.localIpv4Addresses()
        HostSession.setState(
            HostUiState.Hosting(
                roomId = roomId,
                port = DEFAULT_PORT,
                addresses = addresses,
                players = emptyList(),
                hostKey = newHub.hostKey,
            ),
        )
        playersJob = scope.launch {
            newHub.players.collect { players ->
                val current = HostSession.state.value
                if (current is HostUiState.Hosting) {
                    HostSession.setState(current.copy(players = players))
                }
                saveSnapshot(newHub, prefs)
            }
        }
        gameJob = scope.launch {
            newHub.hostGame.collect { game ->
                val current = HostSession.state.value
                if (current is HostUiState.Hosting) {
                    HostSession.setState(
                        current.copy(
                            roundState = game.roundState,
                            target = game.target,
                            guessedCount = game.guessedSeatIds.size,
                            guesses = game.guesses,
                            winnerSeatId = game.winnerSeatId,
                            game = game.game,
                            llPhase = game.llPhase,
                            llRoundNumber = game.llRoundNumber,
                            llTokenTarget = game.llTokenTarget,
                            llTokens = game.llTokens,
                            llRoundWinnerSeatIds = game.llRoundWinnerSeatIds,
                            llMatchWinnerSeatId = game.llMatchWinnerSeatId,
                            llActivePlayers = game.llActivePlayers,
                        ),
                    )
                }
                saveSnapshot(newHub, prefs)
            }
        }
        // Foreground notification must be posted within 5 seconds of startForegroundService.
        startForeground(NOTIFICATION_ID, buildNotification(roomId))
        acquireWakeLock()
        scope.launch {
            try {
                val appContext = applicationContext
                val started = embeddedServer(CIO, port = DEFAULT_PORT, host = "0.0.0.0") {
                    roundtableModule(
                        config = RoomConfig(roomId = roomId),
                        assets = AndroidAssetLoader(appContext),
                        hub = newHub,
                    )
                }.start(wait = false)
                server = started
            } catch (error: Exception) {
                HostSession.setState(HostUiState.Failed(error.message ?: "Could not start the host server."))
                stopSelf()
            }
        }
    }

    private fun stopHosting() {
        playersJob?.cancel()
        playersJob = null
        gameJob?.cancel()
        gameJob = null
        val current = server
        server = null
        if (current != null) {
            scope.launch { runCatching { current.stop(500, 1500) } }
        }
        hub = null
        releaseWakeLock()
        HostSession.setState(HostUiState.Idle)
    }

    private fun acquireWakeLock() {
        if (wakeLock != null) return
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Roundtable::HostWakeLock").apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Roundtable hosting",
                NotificationManager.IMPORTANCE_LOW,
            ).apply { description = "Shown while this phone hosts a room." }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(roomId: String): Notification {
        // Stopping hosting asks for confirmation in the app, so the notification
        // action opens that dialog instead of stopping the room straight away.
        val stopIntent = Intent(this, MainActivity::class.java).apply {
            action = MainActivity.ACTION_CONFIRM_STOP
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val stopPending = PendingIntent.getActivity(
            this,
            0,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Room $roomId")
            .setContentText("Hosting on port $DEFAULT_PORT. Guests join on the same Wi-Fi.")
            .setOngoing(true)
            .addAction(android.R.drawable.ic_delete, "Stop hosting", stopPending)
            .build()
    }

    private suspend fun saveSnapshot(hub: RoomHub, prefs: android.content.SharedPreferences) {
        val snapshot = hub.snapshot()
        val raw = Json.encodeToString(RoomSnapshot.serializer(), snapshot)
        prefs.edit().putString(KEY_SNAPSHOT, raw).apply()
    }

    private fun randomRoomId(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val random = SecureRandom()
        return buildString { repeat(4) { append(alphabet[random.nextInt(alphabet.length)]) } }
    }

    companion object {
        var instance: HostService? = null
        const val ACTION_START = "com.shitdroid.roundtable.action.START_HOSTING"
        const val ACTION_STOP = "com.shitdroid.roundtable.action.STOP_HOSTING"
        const val CHANNEL_ID = "roundtable_host"
        const val NOTIFICATION_ID = 1
        const val PREFS_NAME = "roundtable_host"
        const val KEY_LAST_ROOM = "last_room_id"
        const val KEY_SNAPSHOT = "room_snapshot"
    }
}
