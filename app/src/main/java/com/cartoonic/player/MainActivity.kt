package com.cartoonic.player

import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import java.util.Locale

private val Carbon = Color(0xFF090A0C)
private val Panel = Color(0xFF17191D)
private val Accent = Color(0xFFE53935)
private val Muted = Color(0xFF9299A3)

class MainActivity : ComponentActivity() {
    private var player: ExoPlayer? = null
    private var equalizer: Equalizer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        player = ExoPlayer.Builder(this).build()
        setContent {
            MaterialTheme {
                PlayerScreen(
                    player = player!!,
                    onPickAudio = { uri ->
                        runCatching {
                            contentResolver.takePersistableUriPermission(
                                uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                            )
                        }
                        player?.setMediaItem(MediaItem.fromUri(uri))
                        player?.prepare()
                        player?.play()
                        attachEqualizer()
                    },
                    onEqualizerChange = { band, value ->
                        runCatching { equalizer?.setBandLevel(band, value.toInt().toShort()) }
                    },
                    equalizerLevels = { readEqualizerLevels() }
                )
            }
        }
    }

    private fun attachEqualizer() {
        runCatching {
            equalizer?.release()
            equalizer = Equalizer(0, player?.audioSessionId ?: 0).apply { enabled = true }
        }
    }

    private fun readEqualizerLevels(): List<Pair<String, IntRange>> {
        val eq = equalizer ?: return emptyList()
        return runCatching {
            val range = eq.bandLevelRange
            (0 until eq.numberOfBands.toInt()).map { index ->
                val center = eq.getCenterFreq(index.toShort()) / 1000
                String.format(Locale.US, "%.0f Hz", center.toFloat()) to
                    (range[0].toInt()..range[1].toInt())
            }
        }.getOrDefault(emptyList())
    }

    override fun onDestroy() {
        equalizer?.release()
        player?.release()
        equalizer = null
        player = null
        super.onDestroy()
    }
}

@Composable
private fun PlayerScreen(
    player: ExoPlayer,
    onPickAudio: (Uri) -> Unit,
    onEqualizerChange: (Short, Float) -> Unit,
    equalizerLevels: () -> List<Pair<String, IntRange>>
) {
    var title by remember { mutableStateOf("Выберите музыкальный файл") }
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableFloatStateOf(0f) }
    var duration by remember { mutableFloatStateOf(1f) }
    var bands by remember { mutableStateOf(emptyList<Pair<String, IntRange>>()) }
    var levels by remember { mutableStateOf(emptyList<Float>()) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            title = uri.lastPathSegment?.substringAfterLast('/') ?: "Локальный трек"
            onPickAudio(uri)
            bands = equalizerLevels()
            levels = bands.map { 0f }
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    LaunchedEffect(player) {
        while (true) {
            duration = player.duration.takeIf { it > 0 }?.toFloat() ?: 1f
            position = player.currentPosition.coerceAtLeast(0).toFloat()
            kotlinx.coroutines.delay(500)
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Carbon) {
        Row(
            modifier = Modifier.fillMaxSize().padding(22.dp),
            horizontalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            Column(
                modifier = Modifier.weight(1.15f).fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("CARTOONIC", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black)
                    Text("CAR AUDIO PLAYER  •  LOCAL MUSIC", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Text("NOW PLAYING", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    Text(title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Spacer(Modifier.height(12.dp))
                    Slider(
                        value = position.coerceIn(0f, duration),
                        onValueChange = { position = it; player.seekTo(it.toLong()) },
                        valueRange = 0f..duration,
                        colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent, inactiveTrackColor = Panel)
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatTime(position), color = Muted, fontSize = 10.sp)
                        Text(formatTime(duration), color = Muted, fontSize = 10.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                        Button(
                            onClick = { picker.launch(arrayOf("audio/*")) },
                            colors = ButtonDefaults.buttonColors(containerColor = Panel),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text("ОТКРЫТЬ ФАЙЛ", color = Color.White, fontSize = 12.sp) }
                        Spacer(Modifier.width(12.dp))
                        Button(
                            onClick = { if (player.isPlaying) player.pause() else player.play() },
                            modifier = Modifier.size(width = 110.dp, height = 54.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Accent),
                            shape = RoundedCornerShape(16.dp)
                        ) { Text(if (playing) "ПАУЗА" else "PLAY", fontWeight = FontWeight.Black) }
                    }
                }
                Text("USB • INTERNAL STORAGE • ANDROID MEDIA", color = Muted, fontSize = 10.sp)
            }

            Column(
                modifier = Modifier.weight(1f).fillMaxHeight()
                    .background(Panel, RoundedCornerShape(20.dp)).padding(18.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("EQUALIZER", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black)
                    Spacer(Modifier.weight(1f))
                    Text("DEVICE DSP", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                if (bands.isEmpty()) {
                    Text(
                        "Эквалайзер появится после запуска трека, если аудиосистема магнитолы поддерживает Android Equalizer.",
                        color = Muted, fontSize = 12.sp
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        bands.forEachIndexed { index, band ->
                            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("${levels.getOrElse(index) { 0f }.toInt()} dB", color = Muted, fontSize = 9.sp)
                                Slider(
                                    value = levels.getOrElse(index) { 0f },
                                    onValueChange = { value ->
                                        levels = levels.toMutableList().also { it[index] = value }
                                        val range = band.second
                                        val millibels = range.first + ((value + 1f) / 2f * (range.last - range.first))
                                        onEqualizerChange(index.toShort(), millibels)
                                    },
                                    valueRange = -1f..1f,
                                    modifier = Modifier.height(130.dp),
                                    colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent)
                                )
                                Text(band.first, color = Color.White, fontSize = 8.sp, maxLines = 1)
                            }
                        }
                    }
                    Text("${bands.size} полос(ы), доступные на устройстве", color = Muted, fontSize = 10.sp)
                }
            }
        }
    }
}

private fun formatTime(ms: Float): String {
    val total = (ms / 1000).toInt().coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
}
