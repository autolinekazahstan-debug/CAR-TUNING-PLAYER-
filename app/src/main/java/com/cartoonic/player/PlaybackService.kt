package com.cartoonic.player

import android.content.Intent
import android.media.audiofx.Equalizer
import android.media.audiofx.Visualizer
import android.os.Binder
import android.os.IBinder
import androidx.media3.common.AudioAttributes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import java.util.Locale
import kotlin.math.sqrt

/**
 * Owns the playback engine independently of the Activity so playback can
 * continue when the player screen is closed or the display is turned off.
 */
@UnstableApi
class PlaybackService : MediaSessionService() {
    private var exoPlayer: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private var equalizer: Equalizer? = null
    private var visualizer: Visualizer? = null

    inner class LocalBinder : Binder() {
        fun getPlayer(): ExoPlayer? = exoPlayer
        fun attachEqualizer(): Boolean = this@PlaybackService.attachEqualizer()
        fun readEqualizerBands(): List<Pair<String, IntRange>> = this@PlaybackService.readEqualizerBands()
        fun setEqualizerBand(band: Short, value: Short) = this@PlaybackService.setEqualizerBand(band, value)
        fun attachVisualizer(onFft: (FloatArray) -> Unit): Boolean = this@PlaybackService.attachVisualizer(onFft)
        fun releaseVisualizer() = this@PlaybackService.releaseVisualizer()
    }

    private val localBinder = LocalBinder()

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        exoPlayer = player
        mediaSession = MediaSession.Builder(this, player).build()
        addSession(mediaSession!!)
    }

    override fun onBind(intent: Intent?): IBinder? {
        val sessionBinder = super.onBind(intent)
        return if (intent?.action == ACTION_BIND_LOCAL) localBinder else sessionBinder
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    private fun attachEqualizer(): Boolean {
        val sessionId = exoPlayer?.audioSessionId ?: 0
        if (sessionId <= 0) return false
        if (equalizer != null) return true
        return runCatching {
            equalizer = Equalizer(0, sessionId).apply { enabled = true }
            true
        }.getOrDefault(false)
    }

    private fun readEqualizerBands(): List<Pair<String, IntRange>> = runCatching {
        val effect = equalizer ?: return emptyList()
        val range = effect.bandLevelRange
        (0 until effect.numberOfBands.toInt()).map { index ->
            val frequencyHz = effect.getCenterFreq(index.toShort()) / 1000
            val label = if (frequencyHz < 1000) {
                "$frequencyHz Гц"
            } else {
                String.format(Locale.US, "%.1f кГц", frequencyHz / 1000f)
            }
            label to (range[0].toInt()..range[1].toInt())
        }
    }.getOrDefault(emptyList())

    private fun setEqualizerBand(band: Short, value: Short) {
        runCatching { equalizer?.setBandLevel(band, value) }
    }

    private fun attachVisualizer(onFft: (FloatArray) -> Unit): Boolean {
        val sessionId = exoPlayer?.audioSessionId ?: 0
        if (sessionId <= 0) return false
        return runCatching {
            releaseVisualizer()
            val effect = Visualizer(sessionId)
            effect.captureSize = Visualizer.getCaptureSizeRange()[1]
            effect.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(v: Visualizer, waveform: ByteArray, samplingRate: Int) = Unit
                override fun onFftDataCapture(v: Visualizer, data: ByteArray, samplingRate: Int) {
                    val output = FloatArray(48)
                    for (index in output.indices) {
                        val bin = (index + 1).coerceAtMost(data.size / 2 - 1)
                        val real = data[bin * 2].toInt()
                        val imaginary = data[bin * 2 + 1].toInt()
                        output[index] = (sqrt((real * real + imaginary * imaginary).toFloat()) / 120f).coerceIn(0f, 1f)
                    }
                    onFft(output)
                }
            }, Visualizer.getMaxCaptureRate() / 2, false, true)
            effect.enabled = true
            visualizer = effect
            true
        }.getOrDefault(false)
    }

    private fun releaseVisualizer() {
        runCatching { visualizer?.release() }
        visualizer = null
    }

    override fun onDestroy() {
        releaseVisualizer()
        runCatching { equalizer?.release() }
        equalizer = null
        mediaSession?.release()
        mediaSession = null
        exoPlayer?.release()
        exoPlayer = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_BIND_LOCAL = "com.cartoonic.player.BIND_LOCAL_PLAYBACK"
    }
}
