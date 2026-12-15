package com.shitdroid.roundtable

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shitdroid.roundtable.protocol.MAX_SEATS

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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = RoundtableColors) {
                HostScreen()
            }
        }
    }
}

@Composable
private fun HostScreen() {
    val context = LocalContext.current
    val state by HostSession.state.collectAsState()
    var permissionDenied by remember { mutableStateOf(false) }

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
                onStop = { HostSession.stop(context) },
                onRefresh = { HostSession.refreshAddresses() },
            )

            is HostUiState.Failed -> FailedContent(
                message = current.message,
                onRetry = ::onHostClick,
            )
        }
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
) {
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

    Text("Guest links", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ink)
            if (state.addresses.isEmpty()) {
        NoticeCard("No address found. Connect to Wi-Fi, then refresh.")
    } else {
        state.addresses.forEach { address ->
            SelectionContainer {
                Text(
                    text = "http://$address:${state.port}/r/${state.roomId}",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Green,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.White)
                        .padding(14.dp),
                )
            }
        }
    }
    Text(
        text = "Guests: join this phone on the same Wi-Fi. Some routers block device-to-device traffic; a hotspot is a fallback.",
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
                )
            }
        }
    }

    Spacer(Modifier.height(8.dp))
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
            onClick = { HostSession.revealRound() },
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
