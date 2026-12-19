package com.shitdroid.roundtable

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.shitdroid.roundtable.protocol.GameCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val Paper = Color(0xFFF9F8F2)
private val Ink = Color(0xFF172823)
private val Green = Color(0xFF225B49)
private val Lime = Color(0xFFD8F58B)
private val Mint = Color(0xFFDFEECB)
private val Muted = Color(0xFF62716A)
private val DangerInk = Color(0xFF9B2C1F)

private val RoundtableColors = lightColorScheme(
    primary = Green,
    onPrimary = Color.White,
    primaryContainer = Mint,
    onPrimaryContainer = Ink,
    background = Paper,
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    surfaceVariant = Paper,
    onSurfaceVariant = Muted,
)

private data class ConfirmRequest(
    val title: String,
    val message: String,
    val confirmLabel: String,
    val onConfirm: () -> Unit,
)

class MainActivity : ComponentActivity() {
    internal var confirmStopRequest by mutableStateOf(false)
        private set

    internal fun consumeConfirmStopRequest(): Boolean {
        val requested = confirmStopRequest
        confirmStopRequest = false
        return requested
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        setContent {
            MaterialTheme(colorScheme = RoundtableColors) {
                ConnectorScreen()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == ACTION_CONFIRM_STOP) {
            confirmStopRequest = true
            intent.action = null
        }
    }

    companion object {
        const val ACTION_CONFIRM_STOP = "com.shitdroid.roundtable.action.CONFIRM_STOP"
    }
}

@Composable
private fun ConnectorScreen() {
    val context = LocalContext.current
    val state by HostSession.state.collectAsState()
    var permissionDenied by remember { mutableStateOf(false) }
    var pendingConfirm by remember { mutableStateOf<ConfirmRequest?>(null) }
    val activity = context as? MainActivity

    fun askStopHosting() {
        pendingConfirm = ConfirmRequest(
            title = "Stop hosting?",
            message = "All rooms close and every guest is disconnected. This cannot be undone.",
            confirmLabel = "Stop hosting",
            onConfirm = { HostSession.stop(context) },
        )
    }

    LaunchedEffect(activity?.confirmStopRequest) {
        if (activity?.consumeConfirmStopRequest() == true) {
            askStopHosting()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            permissionDenied = false
            HostSession.start(context)
        } else {
            permissionDenied = true
        }
    }

    fun onHostClick() {
        val needsLocalNetwork = Build.VERSION.SDK_INT >= 37 &&
            context.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED
        if (needsLocalNetwork) {
            permissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        } else {
            HostSession.start(context)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Paper)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Image(
                painter = painterResource(R.drawable.ic_roundtable_mark),
                contentDescription = null,
                modifier = Modifier.size(36.dp),
            )
            Text(
                text = "roundtable.",
                fontSize = 30.sp,
                fontWeight = FontWeight.Black,
                color = Ink,
            )
        }
        Text(
            text = "CONNECTOR · LOCAL PARTY GAMES",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp,
            color = Muted,
        )

        when (val current = state) {
            is HostUiState.Idle -> IdleContent(
                permissionDenied = permissionDenied,
                onHostClick = ::onHostClick,
            )

            is HostUiState.Hosting -> HostingContent(
                state = current,
                onNewRoom = { HostSession.createRoom() },
                onCloseRoom = { room ->
                    pendingConfirm = ConfirmRequest(
                        title = "Close room ${room.roomId}?",
                        message = "Everyone in this room is disconnected. Its players, game and scores are removed. This cannot be undone.",
                        confirmLabel = "Close room",
                        onConfirm = { HostSession.closeRoom(room.roomId) },
                    )
                },
                onStop = { askStopHosting() },
                onRefresh = { HostSession.refreshAddresses() },
            )

            is HostUiState.Failed -> FailedContent(
                message = current.message,
                onRetry = ::onHostClick,
            )
        }
    }

    pendingConfirm?.let { request ->
        AlertDialog(
            onDismissRequest = { pendingConfirm = null },
            title = { Text(request.title) },
            text = { Text(request.message) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingConfirm = null
                        request.onConfirm()
                    },
                ) {
                    Text(request.confirmLabel, color = Green, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirm = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun IdleContent(permissionDenied: Boolean, onHostClick: () -> Unit) {
    Text(
        text = "Good company. Great games.",
        fontSize = 26.sp,
        fontWeight = FontWeight.Bold,
        color = Ink,
    )
    Text(
        text = "Run one or more game rooms on this phone. Guests join from their own phone browser on the same Wi-Fi. No internet and no account needed.",
        fontSize = 15.sp,
        color = Muted,
    )
    Button(
        onClick = onHostClick,
        modifier = Modifier.fillMaxWidth().height(52.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Color.White),
    ) {
        Text("Start hosting", fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
    if (permissionDenied) {
        NoticeCard("Local network permission is needed. Allow it in Settings, then try again.")
    }
    NoticeCard(
        "This phone is only the connector. Game controls are in each room's browser page. " +
            "The first player who joins a room is its host. The host phone never sees secret cards, roles or targets.",
    )
}

@Composable
private fun HostingContent(
    state: HostUiState.Hosting,
    onNewRoom: () -> Unit,
    onCloseRoom: (HostRoom) -> Unit,
    onStop: () -> Unit,
    onRefresh: () -> Unit,
) {
    val primaryAddress = state.addresses.firstOrNull()

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Green),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "CONNECTOR",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.3.sp,
                color = Lime,
            )
            Text(
                text = "${state.rooms.size} open ${if (state.rooms.size == 1) "room" else "rooms"}",
                fontSize = 28.sp,
                fontWeight = FontWeight.Black,
                color = Color.White,
            )
            Text(
                text = "Server running on port ${state.port}. Each room has its own code, link and host.",
                fontSize = 13.sp,
                color = Color(0xFFE1F1E3),
            )
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Button(
            onClick = onNewRoom,
            modifier = Modifier.weight(1f).height(50.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Color.White),
        ) {
            Text("New room", fontWeight = FontWeight.Bold)
        }
        OutlinedButton(
            onClick = onRefresh,
            modifier = Modifier.weight(1f).height(50.dp),
        ) {
            Text("Refresh link")
        }
    }

    if (primaryAddress == null) {
        NoticeCard("No address found. Connect to Wi-Fi, then tap Refresh link.")
    }

    if (state.rooms.isEmpty()) {
        NoticeCard("No rooms are open. Tap New room to create one for your next group.")
    } else {
        state.rooms.forEach { room ->
            RoomCard(
                room = room,
                address = primaryAddress,
                port = state.port,
                onClose = { onCloseRoom(room) },
            )
        }
    }

    NoticeCard(
        "To play in one room, tap Play here on that room. It opens the room with a private host key so you become its host. " +
            "In every other room, the first player who joins is the host. Use Play here in only one room.",
    )

    OutlinedButton(
        onClick = onStop,
        modifier = Modifier.fillMaxWidth().height(50.dp),
    ) {
        Text("Stop hosting", color = DangerInk, fontWeight = FontWeight.Bold)
    }
    Spacer(Modifier.height(2.dp))
    Text(
        text = "Guests scan the QR code or open the link on the same Wi-Fi. Some routers block device-to-device traffic; a hotspot is a fallback.",
        fontSize = 13.sp,
        color = Muted,
    )
}

@Composable
private fun RoomCard(
    room: HostRoom,
    address: String?,
    port: Int,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color.White),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ROOM CODE",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.3.sp,
                        color = Green,
                    )
                    Text(
                        text = room.roomId,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 4.sp,
                        color = Ink,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = gameLabel(room.game),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Green,
                    )
                    Text(
                        text = room.phaseLabel,
                        fontSize = 13.sp,
                        color = Muted,
                    )
                }
            }

            Text(
                text = room.hostName?.let { "Host: $it" }
                    ?: "No host yet. The first player to join is the host.",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = Ink,
            )
            Text(
                text = "Players (${room.players.size}): " +
                    if (room.players.isEmpty()) "none yet" else room.players.joinToString(", ") { it.name },
                fontSize = 13.sp,
                color = Muted,
            )

            if (address == null) {
                NoticeCard("No Wi-Fi address found. Connect to Wi-Fi, then tap Refresh link.")
            } else {
                val link = guestLink(address, port, room.roomId)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    QrCode(
                        text = link,
                        description = "QR code to join room ${room.roomId}",
                    )
                }
                SelectionContainer {
                    Text(
                        text = link,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Green,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Paper)
                            .padding(12.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = { shareGuestLink(context, link, room.roomId) },
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Text("Share")
                    }
                    Button(
                        onClick = { openGuestLink(context, hostGuestLink(link, room.hostKey)) },
                        modifier = Modifier.weight(1f).height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Color.White),
                    ) {
                        Text("Play here", fontWeight = FontWeight.Bold)
                    }
                }
            }

            OutlinedButton(
                onClick = onClose,
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Text("Close room", color = DangerInk)
            }
        }
    }
}

@Composable
private fun FailedContent(message: String, onRetry: () -> Unit) {
    Text("Could not start hosting", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink)
    NoticeCard(message)
    Button(
        onClick = onRetry,
        modifier = Modifier.fillMaxWidth().height(50.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Color.White),
    ) {
        Text("Try again", fontWeight = FontWeight.Bold)
    }
}

private fun gameLabel(game: String): String = GameCatalog.nameOf(game)

private fun guestLink(address: String, port: Int, roomId: String): String = "http://$address:$port/r/$roomId"

/** Same room link, with the host-only key in the URL fragment. Do not share this link. */
private fun hostGuestLink(link: String, hostKey: String): String {
    if (hostKey.isBlank()) return link
    return "$link#host=$hostKey"
}

private fun shareGuestLink(context: Context, link: String, roomId: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Join Roundtable room $roomId")
        putExtra(Intent.EXTRA_TEXT, "Join Roundtable room $roomId: $link")
    }
    context.startActivity(Intent.createChooser(intent, "Share room link"))
}

private fun openGuestLink(context: Context, link: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
    }
}

@Composable
private fun QrCode(text: String, description: String) {
    val image by produceState<ImageBitmap?>(initialValue = null, text) {
        value = withContext(Dispatchers.Default) {
            generateQrBitmap(text, 640).asImageBitmap()
        }
    }
    image?.let { bitmap ->
        Image(
            bitmap = bitmap,
            contentDescription = description,
            modifier = Modifier.size(180.dp),
            contentScale = ContentScale.Fit,
        )
    }
}

private fun generateQrBitmap(text: String, size: Int): Bitmap {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    val pixels = IntArray(size * size)
    for (y in 0 until size) {
        val row = y * size
        for (x in 0 until size) {
            pixels[row + x] = if (matrix[x, y]) {
                android.graphics.Color.BLACK
            } else {
                android.graphics.Color.WHITE
            }
        }
    }
    return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
        setPixels(pixels, 0, size, 0, 0, size, size)
    }
}

@Composable
private fun NoticeCard(text: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFF9E8BD)),
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            color = Color(0xFF574526),
            modifier = Modifier.padding(14.dp),
        )
    }
}
