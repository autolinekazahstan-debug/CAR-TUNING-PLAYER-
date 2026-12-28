package com.cartoonic.player

import java.util.Locale

private val SUPPORTED_AUDIO_EXTENSIONS = setOf(
    "mp3", "flac", "wav", "m4a", "aac", "ogg", "opus", "wma"
)

/** Returns true when a SAF document advertises audio MIME or a supported filename extension. */
internal fun isSupportedAudioFile(name: String?, mimeType: String?): Boolean {
    if (mimeType?.startsWith("audio/", ignoreCase = true) == true) return true
    val extension = name
        ?.substringAfterLast('.', missingDelimiterValue = "")
        ?.lowercase(Locale.ROOT)
    return extension in SUPPORTED_AUDIO_EXTENSIONS
}
