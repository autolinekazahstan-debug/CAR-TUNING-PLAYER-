package com.cartoonic.player

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.Equalizer
import android.media.audiofx.Visualizer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.documentfile.provider.DocumentFile
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val Bg = Color(0xFF08090C)
private val Panel = Color(0xFF15181E)
private val Panel2 = Color(0xFF20242B)
private val Red = Color(0xFFE53935)
private val Grey = Color(0xFF9299A3)
private val Cyan = Color(0xFF42D9FF)
private val Purple = Color(0xFF9B78FF)
private data class Track(val uri: Uri, val name: String)
private enum class VisualMode(val label: String) { SPECTRUM("SPECTRUM"), COSMOS("COSMOS"), GALAXY("GALAXY"), PULSE("PULSE"), WAVES("WAVES") }

class MainActivity : ComponentActivity() {
    private var player: ExoPlayer? = null
    private var eq: Equalizer? = null
    private var visualizer: Visualizer? = null
    private val fft = mutableStateOf(FloatArray(48))
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        player = ExoPlayer.Builder(this).build()
        setContent { MaterialTheme { CartoonicApp(player!!, fft.value, ::attachEq, ::attachVisualizer, ::setEqBand, ::eqBands) } }
    }
    private fun attachEq() {
        val id = player?.audioSessionId ?: 0
        if (id <= 0) { Handler(Looper.getMainLooper()).postDelayed({ attachEq() }, 300); return }
        runCatching { eq?.release(); eq = Equalizer(0, id).apply { enabled = true } }
    }
    private fun attachVisualizer() {
        val id = player?.audioSessionId ?: 0
        if (id <= 0) { Handler(Looper.getMainLooper()).postDelayed({ attachVisualizer() }, 300); return }
        runCatching {
            visualizer?.release()
            val v = Visualizer(id)
            v.captureSize = Visualizer.getCaptureSizeRange()[1]
            v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(v: Visualizer, waveform: ByteArray, rate: Int) {}
                override fun onFftDataCapture(v: Visualizer, data: ByteArray, rate: Int) {
                    val out = FloatArray(48)
                    for (i in out.indices) {
                        val bin = (i + 1).coerceAtMost(data.size / 2 - 1)
                        val re = data[bin * 2].toInt()
                        val im = data[bin * 2 + 1].toInt()
                        out[i] = (kotlin.math.sqrt((re * re + im * im).toFloat()) / 120f).coerceIn(0f, 1f)
                    }
                    fft.value = out
                }
            }, Visualizer.getMaxCaptureRate() / 2, false, true)
            v.enabled = true
            visualizer = v
        }
    }
    private fun setEqBand(band: Short, value: Short) { runCatching { eq?.setBandLevel(band, value) } }
    private fun eqBands(): List<Pair<String, IntRange>> = runCatching {
        val e = eq ?: return emptyList()
        val range = e.bandLevelRange
        (0 until e.numberOfBands.toInt()).map { i ->
            val hz = e.getCenterFreq(i.toShort()) / 1000f
            String.format(Locale.US, "%.1f kHz", hz / 1000f) to (range[0].toInt()..range[1].toInt())
        }
    }.getOrDefault(emptyList())
    override fun onDestroy() {
        runCatching { visualizer?.release(); eq?.release(); player?.release() }
        super.onDestroy()
    }
}

@Composable
private fun CartoonicApp(
    player: ExoPlayer, spectrum: FloatArray,
    attachEq: () -> Unit, attachVisualizer: () -> Unit,
    setEqBand: (Short, Short) -> Unit, readBands: () -> List<Pair<String, IntRange>>
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("cartoonic_player", Context.MODE_PRIVATE) }
    var tracks by remember { mutableStateOf(emptyList<Track>()) }
    var current by remember { mutableIntStateOf(-1) }
    var title by remember { mutableStateOf("Добавьте музыку") }
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableFloatStateOf(0f) }
    var duration by remember { mutableFloatStateOf(1f) }
    var screen by remember { mutableStateOf("LIBRARY") }
    var mode by remember { mutableStateOf(runCatching { VisualMode.valueOf(prefs.getString("mode", "SPECTRUM")!!) }.getOrDefault(VisualMode.SPECTRUM)) }
    var bands by remember { mutableStateOf(emptyList<Pair<String, IntRange>>()) }
    var gains by remember { mutableStateOf(emptyList<Float>()) }
    var eqReady by remember { mutableStateOf(false) }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) attachVisualizer() }
    fun playIndex(index: Int) {
        if (tracks.isEmpty()) return
        val safe = ((index % tracks.size) + tracks.size) % tracks.size
        current = safe
        title = tracks[safe].name
        player.setMediaItems(tracks.map { MediaItem.fromUri(it.uri) }, safe, 0L)
        player.prepare()
        player.play()
        attachEq()
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) attachVisualizer() else micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }
    val multiPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            val additions = uris.mapNotNull { uri ->
                runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                val name = queryName(context, uri)
                Track(uri, name)
            }
            tracks = (tracks + additions).distinctBy { it.uri }
            if (current < 0 && tracks.isNotEmpty()) { current = 0; title = tracks[0].name }
        }
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(tree, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
            val found = mutableListOf<Track>()
            fun scan(folder: DocumentFile, depth: Int) {
                if (depth > 8) return
                folder.listFiles().forEach { file ->
                    if (file.isDirectory) scan(file, depth + 1)
                    else if (file.isFile && (file.type?.startsWith("audio/") == true || file.name?.matches(Regex("(?i).*\\.(mp3|flac|wav|m4a|aac|ogg|opus|wma)$")) == true)) {
                        found.add(Track(file.uri, file.name ?: "Аудиофайл"))
                    }
                }
            }
            runCatching { DocumentFile.fromTreeUri(context, tree)?.let { scan(it, 0) } }
            tracks = (tracks + found).distinctBy { it.uri }
            if (current < 0 && tracks.isNotEmpty()) { current = 0; title = tracks[0].name }
        }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(value: Boolean) { playing = value }
            override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                current = player.currentMediaItemIndex
                title = tracks.getOrNull(current)?.name ?: item?.mediaMetadata?.title?.toString() ?: title
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    LaunchedEffect(player) {
        while (true) {
            duration = player.duration.takeIf { it > 0 }?.toFloat() ?: 1f
            position = player.currentPosition.coerceAtLeast(0).toFloat()
            if (!eqReady && player.audioSessionId > 0) {
                attachEq()
                val actual = readBands()
                if (actual.isNotEmpty()) { bands = actual; gains = actual.map { 0f }; eqReady = true }
            }
            delay(350)
        }
    }

    Surface(Modifier.fillMaxSize(), color = Bg) {
        Row(Modifier.fillMaxSize().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1.15f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("CAR TUNING KZ", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
                        Text("PREMIUM CAR AUDIO  •  PLAYER", color = Red, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                    Text("LOCAL • USB", color = Grey, fontSize = 9.sp)
                }
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.weight(0.72f).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(Panel), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.size(112.dp).clip(RoundedCornerShape(18.dp)).background(Panel2), contentAlignment = Alignment.Center) {
                                Text("♫", color = Red, fontSize = 64.sp, fontWeight = FontWeight.Black)
                            }
                            Text("NOW PLAYING", color = Red, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(if (playing) "PLAYING" else "READY", color = Grey, fontSize = 9.sp)
                        }
                    }
                    Column(Modifier.weight(1.5f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("LIVE VISUALIZER", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Black)
                            Spacer(Modifier.weight(1f))
                            Text(if (playing) "● LIVE" else "STANDBY", color = Red, fontSize = 9.sp)
                        }
                        AudioVisual(mode, playing, spectrum, Modifier.weight(1f).fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            VisualMode.values().forEach { item ->
                                val active = item == mode
                                Text(item.label, color = if (active) Color.White else Grey, fontSize = 8.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).background(if (active) Red.copy(.28f) else Panel2).clickable {
                                        mode = item; prefs.edit().putString("mode", item.name).apply()
                                    }.padding(vertical = 8.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            }
                        }
                    }
                }
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Panel).padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Slider(value = position.coerceIn(0f, duration), onValueChange = { position = it; player.seekTo(it.toLong()) }, valueRange = 0f..duration,
                        colors = SliderDefaults.colors(thumbColor = Red, activeTrackColor = Red, inactiveTrackColor = Panel2))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatTime(position), color = Grey, fontSize = 9.sp); Text(formatTime(duration), color = Grey, fontSize = 9.sp)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        TransportButton("⏮", "PREV") { if (tracks.isNotEmpty()) playIndex(if (current <= 0) tracks.lastIndex else current - 1) }
                        TransportButton(if (playing) "Ⅱ" else "▶", if (playing) "PAUSE" else "PLAY", true) {
                            if (player.mediaItemCount == 0 && tracks.isNotEmpty()) playIndex(current.coerceAtLeast(0))
                            else if (playing) player.pause() else player.play()
                        }
                        TransportButton("■", "STOP") { player.pause(); player.seekTo(0); playing = false }
                        TransportButton("⏭", "NEXT") { if (tracks.isNotEmpty()) playIndex(current + 1) }
                    }
                }
            }
            Column(Modifier.weight(0.95f).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(Panel).padding(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NavTab("LIBRARY", screen == "LIBRARY") { screen = "LIBRARY" }
                    NavTab("EQUALIZER", screen == "EQ") { screen = "EQ" }
                }
                Spacer(Modifier.height(10.dp))
                if (screen == "LIBRARY") {
                    Text("MUSIC LIBRARY  •  ${tracks.size} TRACKS", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Black)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(onClick = { multiPicker.launch(arrayOf("audio/*")) }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Red), contentPadding = PaddingValues(4.dp)) { Text("+ FILES", fontSize = 10.sp) }
                        Button(onClick = { folderPicker.launch(null) }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Panel2), contentPadding = PaddingValues(4.dp)) { Text("+ USB / FOLDER", fontSize = 10.sp) }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (tracks.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("Добавь песни с телефона\nили выбери папку USB-флешки", color = Grey, fontSize = 12.sp, lineHeight = 19.sp)
                        }
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            itemsIndexed(tracks) { index, track ->
                                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(if (index == current) Red.copy(.16f) else Panel2)
                                    .clickable { playIndex(index) }.padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(if (index == current && playing) "♫" else "♪", color = Red, fontSize = 18.sp)
                                    Spacer(Modifier.width(8.dp))
                                    Text(track.name, color = if (index == current) Color.White else Grey, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    Text("▶", color = Red, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                } else {
                    Text("12-BAND / DEVICE EQUALIZER", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Black)
                    Text("Доступные полосы зависят от аудиосистемы Android", color = Grey, fontSize = 9.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("FLAT", "BASS", "ROCK", "POP", "JAZZ").forEach { preset ->
                            Text(preset, color = Color.White, fontSize = 8.sp, modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(Panel2).clickable {
                                val factor = when (preset) { "BASS" -> 0.8f; "ROCK" -> 0.55f; "POP" -> 0.35f; "JAZZ" -> 0.25f; else -> 0f }
                                gains = bands.mapIndexed { i, _ -> when (preset) { "FLAT" -> 0f; "BASS" -> if (i < bands.size / 3) factor else 0f; "ROCK" -> if (i % 3 == 0) factor else -0.2f; "POP" -> if (i in bands.size/3..(bands.size*2/3)) factor else 0f; else -> if (i > bands.size/2) factor else -0.1f } }
                                gains.forEachIndexed { i, g -> bands.getOrNull(i)?.let { b -> val db = (b.second.first + ((g + 1f) / 2f * (b.second.last - b.second.first))).toInt().toShort(); setEqBand(i.toShort(), db) } }
                            }.padding(horizontal = 5.dp, vertical = 7.dp))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    if (bands.isEmpty()) {
                        Text("Запусти трек, чтобы подключить системный эквалайзер. Если устройство не предоставляет эффект Equalizer, полосы недоступны.", color = Grey, fontSize = 11.sp)
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
                            bands.forEachIndexed { i, band ->
                                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("${gains.getOrElse(i) { 0f }.toInt()}", color = Grey, fontSize = 7.sp)
                                    Slider(value = gains.getOrElse(i) { 0f }, onValueChange = { value ->
                                        gains = gains.toMutableList().also { it[i] = value }
                                        val db = (band.second.first + ((value + 1f) / 2f * (band.second.last - band.second.first))).toInt().toShort()
                                        setEqBand(i.toShort(), db)
                                    }, valueRange = -1f..1f, modifier = Modifier.height(130.dp).width(28.dp).rotate(270f),
                                        colors = SliderDefaults.colors(thumbColor = Red, activeTrackColor = Red))
                                    Text(band.first, color = Grey, fontSize = 6.sp, maxLines = 1)
                                }
                            }
                        }
                        Text("${bands.size} реальных полос устройства", color = Grey, fontSize = 9.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun NavTab(label: String, active: Boolean, onClick: () -> Unit) {
    Text(label, color = if (active) Color.White else Grey, fontSize = 10.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(if (active) Red else Panel2).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp))
}
@Composable
private fun TransportButton(symbol: String, label: String, primary: Boolean = false, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 5.dp)) {
        Box(Modifier.size(if (primary) 48.dp else 38.dp).clip(CircleShape).background(if (primary) Red else Panel2), contentAlignment = Alignment.Center) {
            Text(symbol, color = Color.White, fontSize = if (primary) 23.sp else 17.sp, fontWeight = FontWeight.Black)
        }
        Text(label, color = Grey, fontSize = 7.sp, fontWeight = FontWeight.Bold)
    }
}
@Composable
private fun AudioVisual(mode: VisualMode, playing: Boolean, spectrum: FloatArray, modifier: Modifier = Modifier) {
    val infinite = rememberInfiniteTransition(label = "motion")
    val t by infinite.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(if (playing) 1600 else 4500, easing = LinearEasing)), label = "phase")
    Canvas(modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xFF030509))) {
        val w = size.width; val h = size.height; val cx = w / 2; val cy = h / 2
        when (mode) {
            VisualMode.SPECTRUM -> repeat(48) { i ->
                val amp = spectrum.getOrElse(i) { 0f }.let { if (playing) it else .06f + .04f * (sin(t + i) + 1f) }
                val bw = w / 70f; val bh = h * (.08f + amp * .85f)
                drawRoundRect(if (i % 5 == 0) Cyan else Red, androidx.compose.ui.geometry.Offset(i * w / 48f, cy - bh/2), androidx.compose.ui.geometry.Size(bw, bh), androidx.compose.ui.geometry.CornerRadius(bw))
            }
            VisualMode.COSMOS -> repeat(110) { i ->
                val x = ((i * 71) % 997) / 997f * w; val y = ((i * 139) % 991) / 991f * h
                drawCircle(if (i % 8 == 0) Cyan else Color.White, 1f + (sin(t + i) + 1f), androidx.compose.ui.geometry.Offset(x + sin(t+i)*4, y))
                val energy = spectrum.average().toFloat().coerceIn(0f,1f)
                drawCircle(Red.copy(alpha = .12f + energy*.25f), h*(.18f+energy*.1f), androidx.compose.ui.geometry.Offset(cx,cy), style = Stroke(2f))
            }
            VisualMode.GALAXY -> repeat(160) { i ->
                val a = i * 2.399f + t * .45f; val r = h * (.03f + (i%50)/50f*.4f + spectrum.getOrElse(i%48){0f}*.08f)
                drawCircle(if (i%4==0) Cyan else Purple, if(i%7==0) 2f else 1f, androidx.compose.ui.geometry.Offset(cx+cos(a)*r,cy+sin(a)*r*.48f))
            }
            VisualMode.PULSE -> repeat(7) { i ->
                val phase = ((t/(2*PI).toFloat()+i/7f)%1f); drawCircle((if(i%2==0) Red else Cyan).copy(alpha=1f-phase), h*(.08f+phase*.48f), androidx.compose.ui.geometry.Offset(cx,cy), style=Stroke(2.5f))
            }
            VisualMode.WAVES -> repeat(5) { line ->
                val p = androidx.compose.ui.graphics.Path()
                for (xStep in 0..120) {
                    val x = w*xStep/120f; val amp = h*(.08f+line*.035f+spectrum.getOrElse(line*8){0f}*.12f)
                    val y = cy + sin(xStep*.11f+t*(1f+line*.1f)+line)*amp
                    if (xStep==0) p.moveTo(x,y) else p.lineTo(x,y)
                }
                drawPath(p, if(line%2==0) Red else Cyan, style=Stroke(2.2f, cap=StrokeCap.Round))
            }
        }
    }
}
private fun queryName(context: Context, uri: Uri): String {
    var name = uri.lastPathSegment ?: "Audio track"
    runCatching { context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) name = it.getString(0) ?: name } }
    return name
}
private fun formatTime(ms: Float): String {
    val sec = (ms / 1000).toInt().coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", sec / 60, sec % 60)
}
