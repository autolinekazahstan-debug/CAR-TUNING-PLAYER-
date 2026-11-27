package com.cartoonic.player

import android.content.Context
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val Carbon = Color(0xFF090A0C)
private val Panel = Color(0xFF17191D)
private val Accent = Color(0xFFE53935)
private val Muted = Color(0xFF9299A3)
private val Cyan = Color(0xFF42D9FF)
private val Violet = Color(0xFF9B78FF)

private enum class VisualMode(val label: String) {
    SPECTRUM("SPECTRUM"), COSMOS("COSMOS"), GALAXY("GALAXY"), PULSE("PULSE"), WAVES("WAVES")
}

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
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences("cartoonic_player", Context.MODE_PRIVATE) }
    var selectedMode by remember {
        mutableStateOf(
            runCatching { VisualMode.valueOf(preferences.getString("visual_mode", "SPECTRUM") ?: "SPECTRUM") }
                .getOrDefault(VisualMode.SPECTRUM)
        )
    }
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
            delay(500)
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Carbon) {
        Row(
            modifier = Modifier.fillMaxSize().padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Column(
                modifier = Modifier.weight(1.15f).fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("CARTOONIC", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black)
                    Text("CAR AUDIO PLAYER  •  LOCAL MUSIC", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("VISUAL ENGINE", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Black)
                        Spacer(Modifier.weight(1f))
                        Text(if (playing) "LIVE MOTION" else "AMBIENT MODE", color = Accent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(6.dp))
                    AnimatedVisualizer(mode = selectedMode, playing = playing)
                    Spacer(Modifier.height(8.dp))
                    Text("ВЫБЕРИ ВИЗУАЛИЗАЦИЮ", color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(5.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        VisualMode.values().forEach { mode ->
                            val active = selectedMode == mode
                            TextButton(
                                onClick = {
                                    selectedMode = mode
                                    preferences.edit().putString("visual_mode", mode.name).apply()
                                },
                                modifier = Modifier.weight(1f).height(34.dp),
                                contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp),
                                colors = ButtonDefaults.textButtonColors(
                                    containerColor = if (active) Accent.copy(alpha = 0.22f) else Panel,
                                    contentColor = if (active) Color.White else Muted
                                ),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(mode.label, fontSize = 8.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                    }
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    Text("NOW PLAYING", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(title, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Slider(
                        value = position.coerceIn(0f, duration),
                        onValueChange = { position = it; player.seekTo(it.toLong()) },
                        valueRange = 0f..duration,
                        colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent, inactiveTrackColor = Panel)
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatTime(position), color = Muted, fontSize = 9.sp)
                        Text(formatTime(duration), color = Muted, fontSize = 9.sp)
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                        Button(
                            onClick = { picker.launch(arrayOf("audio/*")) },
                            colors = ButtonDefaults.buttonColors(containerColor = Panel),
                            shape = RoundedCornerShape(12.dp)
                        ) { Text("ОТКРЫТЬ ФАЙЛ", color = Color.White, fontSize = 11.sp) }
                        Spacer(Modifier.width(10.dp))
                        Button(
                            onClick = { if (player.isPlaying) player.pause() else player.play() },
                            modifier = Modifier.size(width = 105.dp, height = 48.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Accent),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text(if (playing) "ПАУЗА" else "PLAY", fontWeight = FontWeight.Black) }
                    }
                }
                Text("USB • INTERNAL STORAGE • ANDROID MEDIA", color = Muted, fontSize = 9.sp)
            }

            Column(
                modifier = Modifier.weight(1f).fillMaxHeight()
                    .background(Panel, RoundedCornerShape(20.dp)).padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("EQUALIZER", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Black)
                    Spacer(Modifier.weight(1f))
                    Text("DEVICE DSP", color = Accent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
                if (bands.isEmpty()) {
                    Text(
                        "Эквалайзер появится после запуска трека, если аудиосистема магнитолы поддерживает Android Equalizer.",
                        color = Muted, fontSize = 12.sp
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        bands.forEachIndexed { index, band ->
                            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("${levels.getOrElse(index) { 0f }.toInt()} dB", color = Muted, fontSize = 8.sp)
                                Slider(
                                    value = levels.getOrElse(index) { 0f },
                                    onValueChange = { value ->
                                        levels = levels.toMutableList().also { it[index] = value }
                                        val range = band.second
                                        val millibels = range.first + ((value + 1f) / 2f * (range.last - range.first))
                                        onEqualizerChange(index.toShort(), millibels)
                                    },
                                    valueRange = -1f..1f,
                                    modifier = Modifier.height(125.dp),
                                    colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent)
                                )
                                Text(band.first, color = Color.White, fontSize = 7.sp, maxLines = 1)
                            }
                        }
                    }
                    Text("${bands.size} полос(ы), доступные на устройстве", color = Muted, fontSize = 9.sp)
                }
            }
        }
    }
}

@Composable
private fun AnimatedVisualizer(mode: VisualMode, playing: Boolean) {
    val transition = rememberInfiniteTransition(label = "visualizer")
    val motion by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (playing) 1800 else 5200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "motion"
    )

    Canvas(
        modifier = Modifier.fillMaxWidth().height(154.dp)
            .background(Color(0xFF05070B), RoundedCornerShape(16.dp))
    ) {
        val w = size.width
        val h = size.height
        val centerX = w / 2f
        val centerY = h / 2f
        val t = motion
        when (mode) {
            VisualMode.SPECTRUM -> {
                val count = 42
                val gap = w * 0.006f
                val barWidth = (w - gap * (count + 1)) / count
                repeat(count) { i ->
                    val wave = (sin(i * 0.43f + t * 1.8f) + cos(i * 0.19f - t * 2.3f)) * 0.5f
                    val idle = if (playing) 0.15f else 0.06f
                    val barHeight = h * (idle + (0.12f + 0.68f * ((wave + 1f) / 2f)))
                    val x = gap + i * (barWidth + gap)
                    drawRoundRect(
                        color = if (i % 4 == 0) Cyan.copy(alpha = 0.88f) else Accent.copy(alpha = 0.9f),
                        topLeft = androidx.compose.ui.geometry.Offset(x, centerY - barHeight / 2f),
                        size = androidx.compose.ui.geometry.Size(barWidth, barHeight),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth / 2f)
                    )
                }
            }
            VisualMode.COSMOS -> {
                repeat(95) { i ->
                    val x = ((i * 73) % 997) / 997f * w
                    val y = ((i * 137) % 991) / 991f * h
                    val twinkle = (0.35f + 0.65f * ((sin(t * 2f + i) + 1f) / 2f))
                    val drift = (sin(t * 0.35f + i * 0.7f) * 5f)
                    drawCircle(
                        color = if (i % 9 == 0) Cyan.copy(alpha = twinkle) else Color.White.copy(alpha = twinkle),
                        radius = if (i % 9 == 0) 2.3f else 1.1f,
                        center = androidx.compose.ui.geometry.Offset(x + drift, y)
                    )
                }
                drawCircle(Accent.copy(alpha = 0.12f), radius = h * 0.34f, center = androidx.compose.ui.geometry.Offset(centerX, centerY))
                drawCircle(Cyan.copy(alpha = 0.28f), radius = h * 0.23f, center = androidx.compose.ui.geometry.Offset(centerX, centerY), style = Stroke(width = 1.5f))
            }
            VisualMode.GALAXY -> {
                repeat(5) { ring ->
                    drawCircle(
                        color = (if (ring % 2 == 0) Violet else Cyan).copy(alpha = 0.16f + ring * 0.035f),
                        radius = h * (0.12f + ring * 0.075f),
                        center = androidx.compose.ui.geometry.Offset(centerX, centerY),
                        style = Stroke(width = 1.4f)
                    )
                }
                repeat(150) { i ->
                    val angle = i * 2.399f + t * (if (i % 2 == 0) 0.55f else -0.35f)
                    val radius = h * (0.025f + (i % 50) / 50f * 0.39f)
                    val x = centerX + cos(angle) * radius
                    val y = centerY + sin(angle) * radius * 0.48f
                    drawCircle(
                        color = if (i % 5 == 0) Cyan.copy(alpha = 0.9f) else Violet.copy(alpha = 0.65f),
                        radius = if (i % 7 == 0) 2f else 1.1f,
                        center = androidx.compose.ui.geometry.Offset(x, y)
                    )
                }
                drawCircle(Accent.copy(alpha = 0.75f), radius = 5f, center = androidx.compose.ui.geometry.Offset(centerX, centerY))
            }
            VisualMode.PULSE -> {
                repeat(6) { ring ->
                    val phase = ((t / (2f * PI).toFloat() + ring / 6f) % 1f)
                    val radius = h * (0.08f + phase * 0.58f)
                    drawCircle(
                        color = (if (ring % 2 == 0) Accent else Cyan).copy(alpha = (1f - phase) * 0.72f),
                        radius = radius,
                        center = androidx.compose.ui.geometry.Offset(centerX, centerY),
                        style = Stroke(width = 2.2f)
                    )
                }
                drawCircle(Color.White.copy(alpha = 0.8f), radius = 4f, center = androidx.compose.ui.geometry.Offset(centerX, centerY))
            }
            VisualMode.WAVES -> {
                repeat(5) { line ->
                    val path = androidx.compose.ui.graphics.Path()
                    val amplitude = h * (0.12f + line * 0.055f)
                    for (step in 0..100) {
                        val x = w * step / 100f
                        val y = centerY + sin(step * 0.105f + t * (1f + line * 0.12f) + line) * amplitude
                        if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        color = (if (line % 2 == 0) Accent else Cyan).copy(alpha = 0.8f - line * 0.1f),
                        style = Stroke(width = 2.2f, cap = StrokeCap.Round)
                    )
                }
            }
        }
    }
}

private fun formatTime(ms: Float): String {
    val total = (ms / 1000).toInt().coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
}
