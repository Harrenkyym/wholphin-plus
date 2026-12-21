package com.github.damontecres.wholphin.util

import android.content.Context
import android.os.Handler
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Wholphin+ (Jaime 21-12): move the audio against the picture, 100 ms at a time, for films whose
 * sound is out of step. Positive: the sound comes later; negative: earlier. Back to 0 with each title.
 */
object PlusAudioDelay {
    private val _delayMs = MutableStateFlow(0L)
    val delayMs: StateFlow<Long> = _delayMs

    @Volatile
    var offsetUs: Long = 0L
        private set

    fun change(deltaMs: Long) = set(_delayMs.value + deltaMs)

    fun set(ms: Long) {
        val v = ms.coerceIn(-10_000L, 10_000L)
        _delayMs.value = v
        offsetUs = v * 1000
    }

    /** "+0,3 s", "-1,2 s", "0 s" */
    fun label(ms: Long): String =
        if (ms == 0L) "0 s" else (if (ms > 0) "+" else "-") + String.format(java.util.Locale("es", "ES"), "%.1f s", kotlin.math.abs(ms) / 1000.0)
}

/**
 * The audio renderer is the player's clock: the picture follows it. Reporting the position moved by
 * the delay makes the picture go ahead of (or behind) the sound by exactly that much.
 */
@UnstableApi
class PlusDelayedAudioRenderer(
    context: Context,
    codecAdapterFactory: MediaCodecAdapter.Factory,
    mediaCodecSelector: MediaCodecSelector,
    enableDecoderFallback: Boolean,
    eventHandler: Handler?,
    eventListener: AudioRendererEventListener?,
    audioSink: AudioSink,
) : MediaCodecAudioRenderer(context, codecAdapterFactory, mediaCodecSelector, enableDecoderFallback, eventHandler, eventListener, audioSink) {
    override fun getPositionUs(): Long = super.getPositionUs() + PlusAudioDelay.offsetUs
}
