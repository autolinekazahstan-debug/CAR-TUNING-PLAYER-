package com.cartoonic.player

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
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
import org.json.JSONArray
import org.json.JSONObject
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
private enum class VisualMode(val label: String) { SPECTRUM("СПЕКТР"), COSMOS("КОСМОС"), GALAXY("ГАЛАКТИКА"), PULSE("ПУЛЬС"), WAVES("ВОЛНЫ") }

class MainActivity : ComponentActivity() {
    private var player: ExoPlayer? = null
    private var isPlaybackServiceBound = false
    private var eq: Equalizer? = null
    private var visualizer: Visualizer? = null
    private val fft = mutableStateOf(FloatArray(48))

    private val playbackConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as? PlaybackService.LocalBinder ?: return
            player = binder.getPlayer()
            player?.let { activePlayer ->
                setContent {
                    MaterialTheme {
                        CartoonicApp(activePlayer, fft.value, ::attachEq, ::attachVisualizer, ::setEqBand, ::eqBands)
                    }
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            player = null
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize(), color = Bg) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Подключение музыкального движка…", color = Color.White)
                    }
                }
            }
        }
        startService(Intent(this, PlaybackService::class.java))
        val bindIntent = Intent(this, PlaybackService::class.java).setAction(PlaybackService.ACTION_BIND_LOCAL)
        isPlaybackServiceBound = bindService(bindIntent, playbackConnection, Context.BIND_AUTO_CREATE)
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
        runCatching { visualizer?.release(); eq?.release() }
        if (isPlaybackServiceBound) unbindService(playbackConnection)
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
    var tracks by remember { mutableStateOf(loadSavedTracks(prefs)) }
    var current by remember { mutableIntStateOf(prefs.getInt("current_track", -1).coerceAtLeast(-1)) }
    var title by remember { mutableStateOf(tracks.getOrNull(current)?.name ?: "Добавьте музыку") }
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableFloatStateOf(0f) }
    var duration by remember { mutableFloatStateOf(1f) }
    var screen by remember { mutableStateOf("LIBRARY") }
    var mode by remember { mutableStateOf(runCatching { VisualMode.valueOf(prefs.getString("mode", "SPECTRUM")!!) }.getOrDefault(VisualMode.SPECTRUM)) }
    var presetIndex by remember { mutableIntStateOf(prefs.getInt("visual_preset", 0).coerceIn(0, 255)) }
    var bands by remember { mutableStateOf(emptyList<Pair<String, IntRange>>()) }
    var gains by remember { mutableStateOf(emptyList<Float>()) }
    var eqReady by remember { mutableStateOf(false) }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) attachVisualizer() }
    fun playIndex(index: Int) {
        if (tracks.isEmpty()) return
        val safe = ((index % tracks.size) + tracks.size) % tracks.size
        current = safe
        prefs.edit().putInt("current_track", safe).apply()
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
    LaunchedEffect(tracks) { saveTracks(prefs, tracks) }
    LaunchedEffect(current) { prefs.edit().putInt("current_track", current).apply() }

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
                        Text("ПРЕМИАЛЬНЫЙ АВТОЗВУК  •  ПЛЕЕР", color = Red, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                    Text("ТЕЛЕФОН • USB", color = Grey, fontSize = 9.sp)
                }
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.weight(0.72f).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(Panel), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.size(112.dp).clip(RoundedCornerShape(18.dp)).background(Panel2), contentAlignment = Alignment.Center) {
                                Text("♫", color = Red, fontSize = 64.sp, fontWeight = FontWeight.Black)
                            }
                            Text("СЕЙЧАС ИГРАЕТ", color = Red, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(if (playing) "ВОСПРОИЗВЕДЕНИЕ" else "ГОТОВ", color = Grey, fontSize = 9.sp)
                        }
                    }
                    Column(Modifier.weight(1.5f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("ЖИВАЯ ВИЗУАЛИЗАЦИЯ", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Black)
                            Spacer(Modifier.weight(1f))
                            Text(if (playing) "● РЕАКЦИЯ" else "ОЖИДАНИЕ", color = Red, fontSize = 9.sp)
                        }
                        AudioVisual(mode, playing, spectrum, presetIndex, Modifier.weight(1f).fillMaxWidth())
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("ОФОРМЛЕНИЕ  ${presetIndex + 1}/256", color = Grey, fontSize = 8.sp, modifier = Modifier.weight(1f))
                            Text("‹", color = Color.White, fontSize = 20.sp, modifier = Modifier.clickable {
                                presetIndex = (presetIndex + 255) % 256
                                prefs.edit().putInt("visual_preset", presetIndex).apply()
                            }.padding(horizontal = 10.dp))
                            Text("›", color = Color.White, fontSize = 20.sp, modifier = Modifier.clickable {
                                presetIndex = (presetIndex + 1) % 256
                                prefs.edit().putInt("visual_preset", presetIndex).apply()
                            }.padding(horizontal = 10.dp))
                        }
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
                        TransportButton("⏮", "НАЗАД") { if (tracks.isNotEmpty()) playIndex(if (current <= 0) tracks.lastIndex else current - 1) }
                        TransportButton(if (playing) "Ⅱ" else "▶", if (playing) "ПАУЗА" else "ПУСК", true) {
                            if (player.mediaItemCount == 0 && tracks.isNotEmpty()) playIndex(current.coerceAtLeast(0))
                            else if (playing) player.pause() else player.play()
                        }
                        TransportButton("■", "СТОП") { player.pause(); player.seekTo(0); playing = false }
                        TransportButton("⏭", "ДАЛЕЕ") { if (tracks.isNotEmpty()) playIndex(current + 1) }
                    }
                }
            }
            Column(Modifier.weight(0.95f).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(Panel).padding(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NavTab("МУЗЫКА", screen == "LIBRARY") { screen = "LIBRARY" }
                    NavTab("ЭКВАЛАЙЗЕР", screen == "EQ") { screen = "EQ" }
                }
                Spacer(Modifier.height(10.dp))
                if (screen == "LIBRARY") {
                    Text("ФОНОТЕКА  •  ${tracks.size} ТРЕКОВ", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Black)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(onClick = { multiPicker.launch(arrayOf("audio/*")) }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Red), contentPadding = PaddingValues(4.dp)) { Text("+ ФАЙЛЫ", fontSize = 10.sp) }
                        Button(onClick = { folderPicker.launch(null) }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Panel2), contentPadding = PaddingValues(4.dp)) { Text("+ USB / ПАПКА", fontSize = 10.sp) }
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
                    Text("ЭКВАЛАЙЗЕР УСТРОЙСТВА", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Black)
                    Text("Доступные полосы зависят от аудиосистемы Android", color = Grey, fontSize = 9.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("РОВНО", "БАС", "РОК", "ПОП", "ДЖАЗ").forEach { preset ->
                            Text(preset, color = Color.White, fontSize = 8.sp, modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(Panel2).clickable {
                                val factor = when (preset) { "БАС" -> 0.8f; "РОК" -> 0.55f; "ПОП" -> 0.35f; "ДЖАЗ" -> 0.25f; else -> 0f }
                                gains = bands.mapIndexed { i, _ -> when (preset) { "РОВНО" -> 0f; "БАС" -> if (i < bands.size / 3) factor else 0f; "РОК" -> if (i % 3 == 0) factor else -0.2f; "ПОП" -> if (i in bands.size/3..(bands.size*2/3)) factor else 0f; else -> if (i > bands.size/2) factor else -0.1f } }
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
private fun AudioVisual(mode: VisualMode, playing: Boolean, spectrum: FloatArray, preset: Int, modifier: Modifier = Modifier) {
    AudioReactiveScene(bands = spectrum, active = playing, mode = mode.ordinal, preset = preset, modifier = modifier)
}
private fun formatTime(ms: Float): String {
    val sec = (ms / 1000).toInt().coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", sec / 60, sec % 60)
}


private fun loadSavedTracks(prefs: android.content.SharedPreferences): List<Track> = runCatching {
    val saved = JSONArray(prefs.getString("saved_tracks", "[]"))
    buildList {
        for (i in 0 until saved.length()) {
            val item = saved.optJSONObject(i) ?: continue
            val uriText = item.optString("uri")
            val name = item.optString("name", "Аудиофайл")
            if (uriText.isNotBlank()) add(Track(Uri.parse(uriText), name))
        }
    }
}.getOrDefault(emptyList())

private fun saveTracks(prefs: android.content.SharedPreferences, tracks: List<Track>) {
    val saved = JSONArray()
    tracks.forEach { track ->
        saved.put(JSONObject().put("uri", track.uri.toString()).put("name", track.name))
    }
    prefs.edit().putString("saved_tracks", saved.toString()).apply()
}

private fun queryName(context: Context, uri: Uri): String {
    val projection = arrayOf(OpenableColumns.DISPLAY_NAME)
    return runCatching {
        context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) cursor.getString(index) else null
            } else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: (uri.lastPathSegment?.substringAfterLast('/') ?: "Аудиофайл")
}
