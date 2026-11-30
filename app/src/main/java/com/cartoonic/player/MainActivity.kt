package com.cartoonic.player

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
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
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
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
private enum class VisualMode(val label: String) { SPECTRUM("СПЕКТР"), COSMOS("КОСМОС"), GALAXY("ГАЛАКТИКА"), PULSE("ПУЛЬС"), WAVES("ВОЛНЫ") }

class MainActivity : ComponentActivity() {
    private var player: ExoPlayer? = null
    private var isPlaybackServiceBound = false
    private var playbackBinder: PlaybackService.LocalBinder? = null
    private val fft = mutableStateOf(FloatArray(48))

    private val playbackConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as? PlaybackService.LocalBinder ?: return
            playbackBinder = binder
            player = binder.getPlayer()
            player?.let { activePlayer ->
                setContent {
                    MaterialTheme {
                        CartoonicApp(activePlayer, fft.value, ::attachVisualizer, ::setEqBand, ::eqBands, ::eqGains, ::setPreampDb, ::getPreampDb)
                    }
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            player = null
            playbackBinder = null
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
        val bindIntent = Intent(this, PlaybackService::class.java).setAction(PlaybackService.ACTION_BIND_LOCAL)
        isPlaybackServiceBound = bindService(bindIntent, playbackConnection, Context.BIND_AUTO_CREATE)
    }
    private fun attachVisualizer() {
        if ((player?.audioSessionId ?: 0) <= 0) {
            Handler(Looper.getMainLooper()).postDelayed({ if (player != null) attachVisualizer() }, 300)
            return
        }
        playbackBinder?.attachVisualizer { values -> fft.value = values }
    }

    private fun setEqBand(band: Short, value: Short) {
        playbackBinder?.setEqualizerBand(band, value)
    }

    private fun eqBands(): List<Pair<String, IntRange>> = playbackBinder?.readEqualizerBands() ?: emptyList()
    private fun eqGains(): List<Float> = playbackBinder?.readEqualizerGains()?.map { (it / 12f).coerceIn(-1f, 1f) } ?: emptyList()
    private fun setPreampDb(value: Float) { playbackBinder?.setDspPreampDb(value) }
    private fun getPreampDb(): Float = playbackBinder?.getDspPreampDb() ?: 0f

    override fun onDestroy() {
        playbackBinder?.releaseVisualizer()
        if (isPlaybackServiceBound) unbindService(playbackConnection)
        super.onDestroy()
    }
}

@Composable
private fun CartoonicApp(
    player: ExoPlayer, spectrum: FloatArray,
    attachVisualizer: () -> Unit,
    setEqBand: (Short, Short) -> Unit,
    readBands: () -> List<Pair<String, IntRange>>,
    readGains: () -> List<Float>,
    setPreamp: (Float) -> Unit,
    readPreamp: () -> Float
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("cartoonic_player", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    var isScanning by remember { mutableStateOf(false) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var libraryMessage by remember { mutableStateOf<String?>(null) }
    var tracks by remember { mutableStateOf(loadSavedTracks(prefs)) }
    var current by remember { mutableIntStateOf(prefs.getInt("current_track", -1).coerceAtLeast(-1)) }
    var title by remember { mutableStateOf(tracks.getOrNull(current)?.name ?: "Добавьте музыку") }
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableFloatStateOf(0f) }
    var duration by remember { mutableFloatStateOf(1f) }
    var screen by remember { mutableStateOf("LIBRARY") }
    var shuffleEnabled by remember { mutableStateOf(prefs.getBoolean("shuffle_enabled", false)) }
    var repeatMode by remember { mutableIntStateOf(prefs.getInt("repeat_mode", Player.REPEAT_MODE_OFF).coerceIn(Player.REPEAT_MODE_OFF, Player.REPEAT_MODE_ALL)) }
    var mode by remember { mutableStateOf(runCatching { VisualMode.valueOf(prefs.getString("mode", "SPECTRUM")!!) }.getOrDefault(VisualMode.SPECTRUM)) }
    var presetIndex by remember { mutableIntStateOf(prefs.getInt("visual_preset", 0).coerceIn(0, 255)) }
    var bands by remember { mutableStateOf(emptyList<Pair<String, IntRange>>()) }
    var gains by remember { mutableStateOf(emptyList<Float>()) }
    var preampDb by remember { mutableFloatStateOf(0f) }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) attachVisualizer() }
    fun playIndex(index: Int) {
        if (tracks.isEmpty()) return
        val safe = ((index % tracks.size) + tracks.size) % tracks.size
        current = safe
        prefs.edit().putInt("current_track", safe).apply()
        title = tracks[safe].name
        playbackError = null
        player.setMediaItems(tracks.map { track -> MediaItem.Builder().setUri(track.uri).setMediaMetadata(MediaMetadata.Builder().setTitle(track.name).build()).build() }, safe, 0L)
        player.prepare()
        player.play()
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) attachVisualizer() else micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }
    val multiPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                isScanning = true
                try {
                    val additions = withContext(Dispatchers.IO) {
                        uris.mapNotNull { uri ->
                            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                            Track(uri, queryName(context, uri))
                        }
                    }
                    tracks = (tracks + additions).distinctBy { it.uri }
                    if (current < 0 && tracks.isNotEmpty()) { current = 0; title = tracks[0].name }
                } finally {
                    isScanning = false
                }
            }
        }
    }
    val m3uImportPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                isScanning = true
                try {
                    val imported = withContext(Dispatchers.IO) { readM3uPlaylist(context, uri) }
                    tracks = (tracks + imported).distinctBy { it.uri }
                    if (current < 0 && tracks.isNotEmpty()) { current = 0; title = tracks[0].name }
                    libraryMessage = if (imported.isEmpty()) "В плейлисте не найдено доступных аудиофайлов" else "Добавлено треков: " + imported.size
                } finally {
                    isScanning = false
                }
            }
        }
    }
    val m3uExportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        if (uri != null) {
            scope.launch {
                isScanning = true
                try {
                    val saved = withContext(Dispatchers.IO) { writeM3uPlaylist(context, uri, tracks) }
                    libraryMessage = if (saved) "Плейлист M3U сохранён" else "Не удалось сохранить плейлист"
                } finally {
                    isScanning = false
                }
            }
        }
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(tree, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
            scope.launch {
                isScanning = true
                try {
                    val found = withContext(Dispatchers.IO) { scanAudioFolder(context, tree) }
                    tracks = (tracks + found).distinctBy { it.uri }
                    if (current < 0 && tracks.isNotEmpty()) { current = 0; title = tracks[0].name }
                } finally {
                    isScanning = false
                }
            }
        }
    }
    LaunchedEffect(tracks) { saveTracks(prefs, tracks) }
    LaunchedEffect(current) { prefs.edit().putInt("current_track", current).apply() }
    LaunchedEffect(shuffleEnabled) {
        player.shuffleModeEnabled = shuffleEnabled
        prefs.edit().putBoolean("shuffle_enabled", shuffleEnabled).apply()
    }
    LaunchedEffect(repeatMode) {
        player.repeatMode = repeatMode
        prefs.edit().putInt("repeat_mode", repeatMode).apply()
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(value: Boolean) { playing = value }
            override fun onShuffleModeEnabledChanged(enabled: Boolean) { shuffleEnabled = enabled }
            override fun onRepeatModeChanged(mode: Int) { repeatMode = mode }
            override fun onPlayerError(error: PlaybackException) {
                playing = false
                playbackError = "Не удалось открыть файл. Проверь USB-накопитель и формат аудио."
            }
            override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                current = player.currentMediaItemIndex
                title = tracks.getOrNull(current)?.name ?: item?.mediaMetadata?.title?.toString() ?: title
            }
        }
        player.addListener(listener)
        playing = player.isPlaying
        val restoredIndex = player.currentMediaItemIndex
        if (restoredIndex >= 0) {
            current = restoredIndex
            title = player.currentMediaItem?.mediaMetadata?.title?.toString() ?: title
        }
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            attachVisualizer()
        }
        onDispose { player.removeListener(listener) }
    }
    LaunchedEffect(player) {
        player.shuffleModeEnabled = shuffleEnabled
        player.repeatMode = repeatMode
        bands = readBands()
        gains = readGains().ifEmpty { bands.map { 0f } }
        preampDb = readPreamp()
        while (true) {
            duration = player.duration.takeIf { it > 0 }?.toFloat() ?: 1f
            position = player.currentPosition.coerceAtLeast(0).toFloat()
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
                            Text(playbackError ?: if (playing) "ВОСПРОИЗВЕДЕНИЕ" else "ГОТОВ", color = if (playbackError != null) Red else Grey, fontSize = 9.sp, maxLines = 2)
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
                            Text("ЦВЕТОВОЙ ВАРИАНТ  ${presetIndex + 1}/256", color = Grey, fontSize = 8.sp, modifier = Modifier.weight(1f))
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
                        TransportButton("⏮", "НАЗАД") { if (player.mediaItemCount > 0) player.seekToPreviousMediaItem() else if (tracks.isNotEmpty()) playIndex(0) }
                        TransportButton(if (playing) "Ⅱ" else "▶", if (playing) "ПАУЗА" else "ПУСК", true) {
                            if (player.mediaItemCount == 0 && tracks.isNotEmpty()) playIndex(current.coerceAtLeast(0))
                            else if (playing) player.pause() else player.play()
                        }
                        TransportButton("■", "СТОП") { player.pause(); player.seekTo(0); playing = false }
                        TransportButton("⏭", "ДАЛЕЕ") { if (player.mediaItemCount > 0) player.seekToNextMediaItem() else if (tracks.isNotEmpty()) playIndex(0) }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        Text(if (shuffleEnabled) "ПЕРЕМЕШАТЬ: ВКЛ" else "ПЕРЕМЕШАТЬ: ВЫКЛ",
                            color = if (shuffleEnabled) Red else Grey, fontSize = 8.sp,
                            modifier = Modifier.clickable { shuffleEnabled = !shuffleEnabled }.padding(5.dp))
                        val repeatLabel = when (repeatMode) {
                            Player.REPEAT_MODE_ONE -> "ПОВТОР: ОДИН"
                            Player.REPEAT_MODE_ALL -> "ПОВТОР: ВСЁ"
                            else -> "ПОВТОР: ВЫКЛ"
                        }
                        Text(repeatLabel, color = if (repeatMode == Player.REPEAT_MODE_OFF) Grey else Red, fontSize = 8.sp,
                            modifier = Modifier.clickable {
                                repeatMode = when (repeatMode) {
                                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                                    else -> Player.REPEAT_MODE_OFF
                                }
                            }.padding(5.dp))
                    }
                }
            }
            Column(Modifier.weight(0.95f).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(Panel).padding(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NavTab("МУЗЫКА", screen == "LIBRARY") { screen = "LIBRARY" }
                    NavTab("ОЧЕРЕДЬ", screen == "QUEUE") { screen = "QUEUE" }
                    NavTab("ЭКВАЛАЙЗЕР", screen == "EQ") { screen = "EQ" }
                }
                Spacer(Modifier.height(10.dp))
                if (screen == "LIBRARY") {
                    Text("ФОНОТЕКА  •  ${tracks.size} ТРЕКОВ", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Black)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(onClick = { multiPicker.launch(arrayOf("audio/*")) }, enabled = !isScanning, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Red), contentPadding = PaddingValues(4.dp)) { Text(if (isScanning) "ПОИСК…" else "+ ФАЙЛЫ", fontSize = 10.sp) }
                        Button(onClick = { folderPicker.launch(null) }, enabled = !isScanning, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Panel2), contentPadding = PaddingValues(4.dp)) { Text(if (isScanning) "ПОИСК…" else "+ USB / ПАПКА", fontSize = 10.sp) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(onClick = { m3uImportPicker.launch(arrayOf("audio/x-mpegurl", "audio/mpegurl", "text/plain")) }, enabled = !isScanning,
                            modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Panel2), contentPadding = PaddingValues(4.dp)) {
                            Text("ИМПОРТ M3U", fontSize = 9.sp)
                        }
                        Button(onClick = { m3uExportPicker.launch("Музыка.m3u") }, enabled = !isScanning && tracks.isNotEmpty(),
                            modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Panel2), contentPadding = PaddingValues(4.dp)) {
                            Text("ЭКСПОРТ M3U", fontSize = 9.sp)
                        }
                    }
                    if (libraryMessage != null) {
                        Text(libraryMessage!!, color = Grey, fontSize = 9.sp)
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
                } else if (screen == "QUEUE") {
                    Text("ОЧЕРЕДЬ  •  " + tracks.size + " ТРЕКОВ", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Black)
                    Spacer(Modifier.height(8.dp))
                    Text("ПЕРЕМЕШИВАНИЕ: " + if (shuffleEnabled) "ВКЛЮЧЕНО" else "ВЫКЛЮЧЕНО", color = Grey, fontSize = 9.sp)
                    Text("ПОВТОР: " + when (repeatMode) {
                        Player.REPEAT_MODE_ONE -> "ОДИН ТРЕК"
                        Player.REPEAT_MODE_ALL -> "ВСЯ ОЧЕРЕДЬ"
                        else -> "ВЫКЛЮЧЕН"
                    }, color = Grey, fontSize = 9.sp)
                    Spacer(Modifier.height(8.dp))
                    if (tracks.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("Очередь появится после добавления музыки", color = Grey, fontSize = 11.sp)
                        }
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            itemsIndexed(tracks) { index, track ->
                                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(if (index == current) Red.copy(.16f) else Panel2)
                                    .clickable { playIndex(index) }.padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(if (index == current) "♫" else (index + 1).toString(), color = Red, fontSize = 12.sp)
                                    Spacer(Modifier.width(8.dp))
                                    Text(track.name, color = if (index == current) Color.White else Grey, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    if (index == current) Text("СЕЙЧАС", color = Red, fontSize = 8.sp)
                                }
                            }
                        }
                    }
                } else {
                    Text("СОБСТВЕННЫЙ 10-ПОЛОСНЫЙ ЭКВАЛАЙЗЕР", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Black)
                    Text("Обработка выполняется внутри музыкального плеера", color = Grey, fontSize = 9.sp)
                    Spacer(Modifier.height(6.dp))
                    Text("ПРЕДУСИЛЕНИЕ  ${String.format(Locale.US, "%.1f дБ", preampDb)}", color = Grey, fontSize = 9.sp)
                    Slider(
                        value = preampDb.coerceIn(-12f, 6f),
                        onValueChange = { value -> preampDb = value; setPreamp(value) },
                        valueRange = -12f..6f,
                        colors = SliderDefaults.colors(thumbColor = Red, activeTrackColor = Red)
                    )
                    Spacer(Modifier.height(4.dp))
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
                        Text("Загрузка полос эквалайзера…", color = Grey, fontSize = 11.sp)
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
                            bands.forEachIndexed { i, band ->
                                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                    val gain = gains.getOrElse(i) { 0f }
                                    val levelMb = (band.second.first + ((gain + 1f) / 2f * (band.second.last - band.second.first))).toInt()
                                    Text(String.format(Locale.US, "%.1f дБ", levelMb / 100f), color = Grey, fontSize = 7.sp)
                                    Slider(value = gain, onValueChange = { value ->
                                        gains = gains.toMutableList().also { it[i] = value }
                                        val db = (band.second.first + ((value + 1f) / 2f * (band.second.last - band.second.first))).toInt().toShort()
                                        setEqBand(i.toShort(), db)
                                    }, valueRange = -1f..1f, modifier = Modifier.height(130.dp).width(28.dp).rotate(270f),
                                        colors = SliderDefaults.colors(thumbColor = Red, activeTrackColor = Red))
                                    Text(band.first, color = Grey, fontSize = 6.sp, maxLines = 1)
                                }
                            }
                        }
                        Text("${bands.size} полос собственной цифровой обработки", color = Grey, fontSize = 9.sp)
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


private fun readM3uPlaylist(context: Context, uri: Uri): List<Track> {
    val result = mutableListOf<Track>()
    var pendingTitle: String? = null
    runCatching {
        context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.useLines { lines ->
            lines.forEach { raw ->
                val line = raw.trim()
                when {
                    line.isEmpty() -> Unit
                    line.startsWith("#EXTINF", ignoreCase = true) -> {
                        pendingTitle = line.substringAfter(',', "").trim().takeIf { it.isNotBlank() }
                    }
                    line.startsWith("#") -> Unit
                    else -> {
                        val trackUri = runCatching { Uri.parse(line) }.getOrNull()
                        val scheme = trackUri?.scheme
                        val supportedScheme = scheme == "content" || scheme == "file"
                        if (trackUri != null && supportedScheme) {
                            val accessible = runCatching {
                                if (scheme == "file") {
                                    trackUri.path?.let { File(it).canRead() } == true
                                } else {
                                    context.contentResolver.openFileDescriptor(trackUri, "r")?.use { true } ?: false
                                }
                            }.getOrDefault(false)
                            if (accessible) {
                                val name = pendingTitle ?: trackUri.lastPathSegment?.substringAfterLast('/') ?: "Аудиофайл"
                                result.add(Track(trackUri, name))
                            }
                        }
                        pendingTitle = null
                    }
                }
            }
        }
    }
    return result
}

private fun writeM3uPlaylist(context: Context, uri: Uri, tracks: List<Track>): Boolean = runCatching {
    val output = context.contentResolver.openOutputStream(uri) ?: error("Не удалось открыть файл")
    output.bufferedWriter(Charsets.UTF_8).use { writer ->
        writer.appendLine("#EXTM3U")
        tracks.forEach { track ->
            val safeTitle = track.name.replace('\n', ' ').replace('\r', ' ')
            writer.appendLine("#EXTINF:-1,$safeTitle")
            writer.appendLine(track.uri.toString())
        }
    }
}.isSuccess

private fun scanAudioFolder(context: Context, tree: Uri): List<Track> {
    val found = mutableListOf<Track>()
    fun scan(folder: DocumentFile, depth: Int) {
        if (depth > 8) return
        folder.listFiles().forEach { file ->
            if (file.isDirectory) {
                scan(file, depth + 1)
            } else if (file.isFile && (file.type?.startsWith("audio/") == true ||
                    file.name?.matches(Regex("(?i).*\\\\.(mp3|flac|wav|m4a|aac|ogg|opus|wma)$")) == true)) {
                found.add(Track(file.uri, file.name ?: "Аудиофайл"))
            }
        }
    }
    runCatching { DocumentFile.fromTreeUri(context, tree)?.let { scan(it, 0) } }
    return found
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
