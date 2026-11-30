package com.cartoonic.player

import android.content.Intent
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
    private val dsp = CarDspProcessor()
    private val dspPrefs by lazy { getSharedPreferences("car_dsp_settings", MODE_PRIVATE) }
    private var visualizer: Visualizer? = null

    inner class LocalBinder : Binder() {
        fun getPlayer(): ExoPlayer? = exoPlayer
        fun readEqualizerBands(): List<Pair<String, IntRange>> = this@PlaybackService.readEqualizerBands()
        fun readEqualizerGains(): List<Float> = (0 until CarDspProcessor.BANDS).map { dsp.getBandGainDb(it) }
        fun setEqualizerBand(band: Short, value: Short) = this@PlaybackService.setEqualizerBand(band, value)
        fun setDspPreampDb(value: Float) = this@PlaybackService.setDspPreampDb(value)
        fun getDspPreampDb(): Float = dsp.getPreampDb()
        fun attachVisualizer(onFft: (FloatArray) -> Unit): Boolean = this@PlaybackService.attachVisualizer(onFft)
        fun releaseVisualizer() = this@PlaybackService.releaseVisualizer()
    }

    private val localBinder = LocalBinder()

    override fun onCreate() {
        super.onCreate()
        restoreDspSettings()
        val player = ExoPlayer.Builder(this, CarAudioRenderersFactory(this, dsp))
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

    private fun readEqualizerBands(): List<Pair<String, IntRange>> =
        (0 until CarDspProcessor.BANDS).map { index ->
            val frequencyHz = CarDspProcessor.getBandCenterFrequencyHz(index)
            val label = if (frequencyHz < 1000f) {
                String.format(Locale.US, "%.1f Гц", frequencyHz)
            } else {
                String.format(Locale.US, "%.1f кГц", frequencyHz / 1000f)
            }
            label to (-1200..1200)
        }

    private fun restoreDspSettings() {
        for (band in 0 until CarDspProcessor.BANDS) {
            dsp.setBandGainDb(band, dspPrefs.getFloat("band_$band", 0f))
        }
        dsp.setPreampDb(dspPrefs.getFloat("preamp_db", 0f))
    }

    private fun setEqualizerBand(band: Short, value: Short) {
        val index = band.toInt()
        val gainDb = (value / 100f).coerceIn(-12f, 12f)
        runCatching {
            dsp.setBandGainDb(index, gainDb)
            dspPrefs.edit().putFloat("band_$index", gainDb).apply()
        }
    }

    private fun setDspPreampDb(value: Float) {
        val bounded = value.coerceIn(-12f, 6f)
        dsp.setPreampDb(bounded)
        dspPrefs.edit().putFloat("preamp_db", bounded).apply()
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
