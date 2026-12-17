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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.shitdroid.roundtable.protocol.GAME_LOVE_LETTER
import com.shitdroid.roundtable.protocol.GAME_SECRET_NUMBER
import com.shitdroid.roundtable.protocol.LL_MAX_PLAYERS
import com.shitdroid.roundtable.protocol.MAX_SEATS
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val Paper = Color(0xFFF9F8F2)
private val Ink = Color(0xFF172823)
private val Green = Color(0xFF225B49)
private val Lime = Color(0xFFD8F58B)
private val Mint = Color(0xFFDFEECB)
private val Muted = Color(0xFF62716A)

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
                HostScreen()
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
private fun HostScreen() {
    val context = LocalContext.current
    val state by HostSession.state.collectAsState()
    var permissionDenied by remember { mutableStateOf(false) }
    var pendingConfirm by remember { mutableStateOf<ConfirmRequest?>(null) }
    val activity = context as? MainActivity

    fun askStopHosting() {
        pendingConfirm = ConfirmRequest(
            title = "Stop hosting?",
            message = "The room closes and every guest is disconnected. This cannot be undone.",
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
        Text(
            text = "roundtable.",
            fontSize = 30.sp,
            fontWeight = FontWeight.Black,
            color = Ink,
        )
        Text(
            text = "OFFLINE PARTY GAMES · NETWORK SPIKE",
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
                onStop = { askStopHosting() },
                onRefresh = { HostSession.refreshAddresses() },
                onAskConfirm = { pendingConfirm = it },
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
        text = "Host a room on this phone. Guests join with their own phone on the same Wi-Fi. No internet and no account needed.",
        fontSize = 15.sp,
        color = Muted,
    )
    Button(
        onClick = onHostClick,
        modifier = Modifier.fillMaxWidth().height(52.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Color.White),
    ) {
        Text("Host a room", fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
    if (permissionDenied) {
        NoticeCard("Local network permission is needed. Allow it in Settings, then try again.")
    }
    NoticeCard(
        "The host runs in the background with a wake lock. " +
            "The host can also play by opening the room link in a browser. " +
            "Secrets stay hidden on this phone until the reveal.",
    )
}

@Composable
private fun HostingContent(
    state: HostUiState.Hosting,
    onStop: () -> Unit,
    onRefresh: () -> Unit,
    onAskConfirm: (ConfirmRequest) -> Unit,
) {
    val context = LocalContext.current
    val primaryLink = state.addresses.firstOrNull()?.let { guestLink(it, state.port) }
    val activeRound = (state.game == GAME_SECRET_NUMBER && state.roundState == "GUESSING") ||
        (state.game == GAME_LOVE_LETTER && state.llPhase == "PLAYING")

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Green),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "ROOM CODE",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.3.sp,
                color = Lime,
            )
            Text(
                text = state.roomId,
                fontSize = 38.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 5.sp,
                color = Color.White,
            )
            Text(
                                 text = "Server running on port ${state.port}. Guests connect to this phone on the same Wi-Fi.",
                fontSize = 13.sp,
                color = Color(0xFFE1F1E3),
            )
        }
    }

    if (primaryLink == null) {
        NoticeCard("No address found. Connect to Wi-Fi, then refresh.")
    } else {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                QrCode(primaryLink)
                Text("Scan to join", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ink)
            }
        }
        Text("Guest link", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ink)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SelectionContainer(modifier = Modifier.weight(1f)) {
                Text(
                    text = primaryLink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Green,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.White)
                        .padding(14.dp),
                )
            }
            OutlinedButton(
                onClick = { shareGuestLink(context, primaryLink, state.roomId) },
                modifier = Modifier.height(52.dp),
            ) {
                Text("Share")
            }
        }
        Button(
            onClick = { openGuestLink(context, hostGuestLink(primaryLink, state.roomId, state.hostKey)) },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Color.White),
        ) {
            Text("Play on this phone", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        if (state.addresses.size > 1) {
            Text(
                text = "If the QR code does not open, try another address:",
                fontSize = 13.sp,
                color = Muted,
            )
            state.addresses.drop(1).forEach { address ->
                val link = guestLink(address, state.port)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SelectionContainer(modifier = Modifier.weight(1f)) {
                        Text(
                            text = link,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Green,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color.White)
                                .padding(12.dp),
                        )
                    }
                    OutlinedButton(onClick = { shareGuestLink(context, link, state.roomId) }) {
                        Text("Share")
                    }
                }
            }
        }
    }
    Text(
        text = "Guests: scan the QR code or open the link on the same Wi-Fi. Some routers block device-to-device traffic; a hotspot is a fallback.",
        fontSize = 13.sp,
        color = Muted,
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        OutlinedButton(
            onClick = onRefresh,
            modifier = Modifier.weight(1f),
        ) {
            Text("Refresh link")
        }
        OutlinedButton(
            onClick = onStop,
            modifier = Modifier.weight(1f),
        ) {
            Text("Stop hosting")
        }
    }

    Spacer(Modifier.height(2.dp))
    Text(
        text = "Players (${state.players.size} / $MAX_SEATS)",
        fontSize = 17.sp,
        fontWeight = FontWeight.Bold,
        color = Ink,
    )
    if (state.players.isEmpty()) {
        NoticeCard("Waiting for players to join. The room stays open until you stop hosting.")
    } else {
        state.players.forEachIndexed { index, player ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = player.name.take(1).uppercase(),
                    fontWeight = FontWeight.Black,
                    color = Green,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .background(Mint)
                        .padding(horizontal = 11.dp, vertical = 6.dp),
                )
                Text(
                    text = player.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Ink,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                    onClick = {
                        onAskConfirm(
                            ConfirmRequest(
                                title = "Remove ${player.name}?",
                                message = "Their seat and progress in this room are removed. They can join again with the room link.",
                                confirmLabel = "Kick",
                                onConfirm = { HostSession.kickPlayer(player.seatId) },
                            ),
                        )
                    },
                    enabled = !activeRound,
                ) {
                    Text("Kick")
                }
            }
        }
        if (activeRound) {
            Text(
                text = "You cannot kick a player during a round.",
                fontSize = 13.sp,
                color = Muted,
            )
        }
    }

    Spacer(Modifier.height(8.dp))
    val canSwitchGame = state.roundState == "LOBBY" &&
        (state.llPhase == "LOBBY" || state.llPhase == "MATCH_OVER")
    if (canSwitchGame) {
        Text("Game", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ink)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = {
                    if (state.llPhase == "MATCH_OVER") {
                        onAskConfirm(
                            ConfirmRequest(
                                title = "Switch to Secret Number?",
                                message = "Switching clears the finished Love Letter match, including tokens and the winner.",
                                confirmLabel = "Switch",
                                onConfirm = { HostSession.selectGame(GAME_SECRET_NUMBER) },
                            ),
                        )
                    } else {
                        HostSession.selectGame(GAME_SECRET_NUMBER)
                    }
                },
                modifier = Modifier.weight(1f),
                enabled = state.game != GAME_SECRET_NUMBER,
            ) {
                Text("Secret Number")
            }
            OutlinedButton(
                onClick = {
                    if (state.llPhase == "MATCH_OVER") {
                        onAskConfirm(
                            ConfirmRequest(
                                title = "Switch to Love Letter?",
                                message = "Switching clears the finished Love Letter match, including tokens and the winner.",
                                confirmLabel = "Switch",
                                onConfirm = { HostSession.selectGame(GAME_LOVE_LETTER) },
                            ),
                        )
                    } else {
                        HostSession.selectGame(GAME_LOVE_LETTER)
                    }
                },
                modifier = Modifier.weight(1f),
                enabled = state.game != GAME_LOVE_LETTER,
            ) {
                Text("Love Letter")
            }
        }
    }

    if (state.game == GAME_SECRET_NUMBER) {
        Text("Secret Number", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ink)
        Text(
            text = "Round: ${state.roundState}. Target: ${state.target ?: "hidden"}. Guessed: ${state.guessedCount}.",
            fontSize = 13.sp,
            color = Muted,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = { HostSession.startRound() },
                modifier = Modifier.weight(1f),
                enabled = state.roundState == "LOBBY",
            ) {
                Text("Start round")
            }
            OutlinedButton(
                onClick = {
                    val missing = state.players.size - state.guessedCount
                    if (missing > 0) {
                        onAskConfirm(
                            ConfirmRequest(
                                title = "Reveal now?",
                                message = "$missing ${if (missing == 1) "player has" else "players have"} not guessed yet. They cannot guess after the reveal.",
                                confirmLabel = "Reveal",
                                onConfirm = { HostSession.revealRound() },
                            ),
                        )
                    } else {
                        HostSession.revealRound()
                    }
                },
                modifier = Modifier.weight(1f),
                enabled = state.roundState == "GUESSING",
            ) {
                Text("Reveal")
            }
            OutlinedButton(
                onClick = { HostSession.newRound() },
                modifier = Modifier.weight(1f),
                enabled = state.roundState == "REVEALED",
            ) {
                Text("New round")
            }
        }
        if (state.roundState == "REVEALED") {
            state.guesses.forEach { guess ->
                Text(
                    text = "${guess.name}: ${guess.value}" +
                        if (guess.seatId == state.winnerSeatId) " (closest)" else "",
                    fontSize = 14.sp,
                    color = Ink,
                )
            }
        }
    } else {
        Text("Love Letter", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ink)
        val phaseText = when (state.llPhase) {
            "PLAYING" -> "Round ${state.llRoundNumber} in play"
            "ROUND_OVER" -> "Round ${state.llRoundNumber} over"
            "MATCH_OVER" -> "Match over"
            else -> "Lobby"
        }
        Text(
            text = "$phaseText. First to ${state.llTokenTarget} tokens wins. 2 to $LL_MAX_PLAYERS players take part; extra guests watch.",
            fontSize = 13.sp,
            color = Muted,
        )
        state.llActivePlayers.forEach { player ->
            Text(
                text = "${player.name}: ${state.llTokens[player.seatId] ?: 0} / ${state.llTokenTarget} tokens",
                fontSize = 14.sp,
                color = Ink,
            )
        }
        val roundWinnerNames = state.llActivePlayers
            .filter { it.seatId in state.llRoundWinnerSeatIds }
            .map { it.name }
        if (state.llPhase == "ROUND_OVER" && roundWinnerNames.isNotEmpty()) {
            Text(
                text = "Round winner: ${roundWinnerNames.joinToString(", ")}",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = Green,
            )
        }
        if (state.llPhase == "MATCH_OVER") {
            val matchWinner = state.llActivePlayers
                .firstOrNull { it.seatId == state.llMatchWinnerSeatId }?.name ?: "Winner"
            Text(
                text = "Match winner: $matchWinner",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = Green,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = { HostSession.startLoveLetterMatch() },
                modifier = Modifier.weight(1f),
                enabled = state.llPhase == "LOBBY" && state.players.size >= 2,
            ) {
                Text("Start match")
            }
            OutlinedButton(
                onClick = { HostSession.nextLoveLetterRound() },
                modifier = Modifier.weight(1f),
                enabled = state.llPhase == "ROUND_OVER",
            ) {
                Text("Next round")
            }
            OutlinedButton(
                onClick = {
                    onAskConfirm(
                        ConfirmRequest(
                            title = "Start a new match?",
                            message = "This clears the current Love Letter match, including tokens and the winner.",
                            confirmLabel = "New match",
                            onConfirm = { HostSession.newLoveLetterMatch() },
                        ),
                    )
                },
                modifier = Modifier.weight(1f),
                enabled = state.llPhase == "ROUND_OVER" || state.llPhase == "MATCH_OVER",
            ) {
                Text("New match")
            }
        }
        if (state.llPhase == "LOBBY") {
            Text(
                text = if (state.players.size < 2) {
                    "At least 2 players must be connected to start."
                } else {
                    "The first ${minOf(state.players.size, LL_MAX_PLAYERS)} connected players play. The rest watch."
                },
                fontSize = 13.sp,
                color = Muted,
            )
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

private fun guestLink(address: String, port: Int): String = "http://$address:$port/"

/** Same room link, with the host-only key in the URL fragment. Do not share this link. */
private fun hostGuestLink(link: String, roomId: String, hostKey: String): String {
    if (hostKey.isBlank()) return link
    val base = if (link.endsWith("/")) link else "$link/"
    return "${base}r/$roomId#host=$hostKey"
}

private fun shareGuestLink(context: Context, link: String, roomId: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Join Roundtable room $roomId")
        putExtra(Intent.EXTRA_TEXT, "Join Roundtable room $roomId: $link")
    }
    context.startActivity(Intent.createChooser(intent, "Share guest link"))
}

private fun openGuestLink(context: Context, link: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
    }
}

@Composable
private fun QrCode(link: String) {
    val image by produceState<ImageBitmap?>(initialValue = null, link) {
        value = withContext(Dispatchers.Default) {
            generateQrBitmap(link, 640).asImageBitmap()
        }
    }
    image?.let { bitmap ->
        Image(
            bitmap = bitmap,
            contentDescription = "QR code to join the room",
            modifier = Modifier.size(220.dp),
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
