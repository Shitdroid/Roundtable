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
import com.shitdroid.roundtable.server.RoomHub
import com.shitdroid.roundtable.server.RoomRegistry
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

/**
 * Keeps one local server open for every room. Rooms can be added and closed
 * while the server runs. The service never runs game rules itself: the first
 * player in each room hosts it from a browser.
 */
class HostService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val registry = RoomRegistry()
    private val lock = Any()
    private val hubs = LinkedHashMap<String, RoomHub>()
    private val roomJobs = mutableMapOf<String, List<Job>>()
    private var server: EmbeddedServer<*, *>? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var notificationPosted = false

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
            else -> startHosting()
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

    /** Creates a new empty room and adds it to the running server. */
    fun createRoom() {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        synchronized(lock) {
            if (server == null && hubs.isEmpty()) return
            var roomId = randomRoomId()
            while (registry.find(roomId) != null || hubs.containsKey(roomId)) {
                roomId = randomRoomId()
            }
            addHubLocked(roomId, prefs)
            saveRoomIdsLocked(prefs)
        }
        publishRooms()
    }

    /** Closes one room and drops its snapshot. Other rooms stay open. */
    fun closeRoom(roomId: String) {
        val key = roomId.uppercase()
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        synchronized(lock) {
            roomJobs.remove(key)?.forEach { it.cancel() }
            hubs.remove(key)
            registry.remove(key)
            prefs.edit().remove(snapshotKey(key)).apply()
            saveRoomIdsLocked(prefs)
        }
        publishRooms()
    }

    private fun startHosting() {
        if (server != null) return
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedIds = prefs.getString(KEY_ROOM_IDS, null)
            ?.split(",")
            ?.map { it.trim().uppercase() }
            ?.filter { it.isNotBlank() }
            ?.distinct()
            .orEmpty()
        val legacyRoom = prefs.getString(KEY_LAST_ROOM, null)?.trim()?.uppercase()?.takeIf { it.isNotBlank() }
        val roomIds = if (savedIds.isNotEmpty()) savedIds else listOf(legacyRoom ?: randomRoomId())
        synchronized(lock) {
            roomIds.forEach { roomId -> addHubLocked(roomId, prefs) }
            if (legacyRoom != null) prefs.edit().putString(KEY_LAST_ROOM, legacyRoom).apply()
            saveRoomIdsLocked(prefs)
        }
        val rooms = currentRooms()
        HostSession.setState(
            HostUiState.Hosting(
                port = DEFAULT_PORT,
                addresses = NetworkUtils.localIpv4Addresses(),
                rooms = rooms,
            ),
        )
        // Foreground notification must be posted within 5 seconds of startForegroundService.
        startForeground(NOTIFICATION_ID, buildNotification(rooms))
        notificationPosted = true
        acquireWakeLock()
        scope.launch {
            try {
                val appContext = applicationContext
                val started = embeddedServer(CIO, port = DEFAULT_PORT, host = "0.0.0.0") {
                    roundtableModule(
                        registry = registry,
                        assets = AndroidAssetLoader(appContext),
                    )
                }.start(wait = false)
                server = started
            } catch (error: Exception) {
                HostSession.setState(HostUiState.Failed(error.message ?: "Could not start the connector server."))
                stopSelf()
            }
        }
    }

    /** Must be called while holding [lock]. Loads the snapshot and starts watching the room. */
    private fun addHubLocked(roomId: String, prefs: android.content.SharedPreferences) {
        if (hubs.containsKey(roomId)) return
        val snapshot = loadSnapshot(prefs, roomId)
        val newHub = RoomHub(roomId, snapshot = snapshot, timerScope = scope)
        hubs[roomId] = newHub
        registry.add(newHub)
        val jobs = listOf(
            scope.launch {
                newHub.players.collect {
                    publishRooms()
                    saveSnapshot(roomId, newHub, prefs)
                }
            },
            scope.launch {
                newHub.hostGame.collect {
                    publishRooms()
                    saveSnapshot(roomId, newHub, prefs)
                }
            },
        )
        roomJobs[roomId] = jobs
    }

    private fun loadSnapshot(prefs: android.content.SharedPreferences, roomId: String): RoomSnapshot? {
        val raw = prefs.getString(snapshotKey(roomId), null)
            ?: if (prefs.getString(KEY_LAST_ROOM, null)?.uppercase() == roomId) {
                prefs.getString(KEY_SNAPSHOT, null)
            } else {
                null
            }
        return raw?.let { value ->
            runCatching { Json.decodeFromString(RoomSnapshot.serializer(), value) }.getOrNull()
        }?.takeIf { it.roomId == roomId }
    }

    private fun saveRoomIdsLocked(prefs: android.content.SharedPreferences) {
        prefs.edit().putString(KEY_ROOM_IDS, hubs.keys.joinToString(",")).apply()
    }

    private fun publishRooms() {
        val rooms = currentRooms()
        HostSession.updateRooms(rooms)
        if (notificationPosted) {
            runCatching {
                val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                manager.notify(NOTIFICATION_ID, buildNotification(rooms))
            }
        }
    }

    private fun currentRooms(): List<HostRoom> = synchronized(lock) {
        hubs.values.map { hub -> toHostRoom(hub) }
    }

    private fun toHostRoom(hub: RoomHub): HostRoom {
        val game = hub.hostGame.value
        return HostRoom(
            roomId = hub.roomId,
            players = hub.players.value,
            hostName = game.hostName,
            game = game.game,
            phaseLabel = game.phaseLabel,
            inPlay = game.inPlay,
            hostKey = hub.hostKey,
        )
    }

    private fun stopHosting() {
        synchronized(lock) {
            roomJobs.values.flatten().forEach { it.cancel() }
            roomJobs.clear()
            val openRooms = hubs.values.toList()
            hubs.clear()
            openRooms.forEach { registry.remove(it.roomId) }
        }
        val current = server
        server = null
        if (current != null) {
            scope.launch { runCatching { current.stop(500, 1500) } }
        }
        notificationPosted = false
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
            ).apply { description = "Shown while this phone hosts rooms." }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(rooms: List<HostRoom>): Notification {
        // Stopping hosting asks for confirmation in the app, so the notification
        // action opens that dialog instead of stopping the rooms straight away.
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
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = if (rooms.size == 1) "Room ${rooms.first().roomId}" else "Roundtable connector"
        val text = when (rooms.size) {
            0 -> "No rooms are open on port $DEFAULT_PORT."
            1 -> "Hosting on port $DEFAULT_PORT. The first player to join is the host."
            else -> "${rooms.size} rooms open: ${rooms.joinToString(", ") { it.roomId }}. Tap to manage rooms."
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(R.drawable.ic_stat_roundtable)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openPending)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_delete, "Stop hosting", stopPending)
            .build()
    }

    private suspend fun saveSnapshot(
        roomId: String,
        hub: RoomHub,
        prefs: android.content.SharedPreferences,
    ) {
        val snapshot = hub.snapshot()
        val raw = Json.encodeToString(RoomSnapshot.serializer(), snapshot)
        prefs.edit().putString(snapshotKey(roomId), raw).apply()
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
        const val KEY_ROOM_IDS = "room_ids"
        const val KEY_LAST_ROOM = "last_room_id"
        const val KEY_SNAPSHOT = "room_snapshot"

        private fun snapshotKey(roomId: String): String = "snapshot_$roomId"
    }
}
