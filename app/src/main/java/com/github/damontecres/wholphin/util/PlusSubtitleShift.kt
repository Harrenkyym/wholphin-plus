package com.github.damontecres.wholphin.util

import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.text.CuesWithTiming
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.extractor.text.subrip.SubripParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jellyfin.sdk.api.client.ApiClient
import timber.log.Timber
import java.util.UUID

/**
 * Wholphin+ (Jaime 21-12): subtitles moved against the picture, 100 ms at a time, with the normal
 * player (the original app only offers it with MPV). The whole text subtitle is asked to the server
 * as SRT once, and while there is a delay the app shows its lines itself, by the playback position:
 * so it works both ways, later and earlier, and with pause and seeking.
 */
@UnstableApi
object PlusSubtitleShift {
    /** True while the app shows the subtitles itself: the player's own cues are ignored */
    @Volatile
    var active: Boolean = false

    private var key: String? = null
    private var lines: List<CuesWithTiming> = emptyList()

    suspend fun load(
        api: ApiClient,
        itemId: UUID,
        mediaSourceId: String,
        index: Int,
    ): Boolean =
        withContext(Dispatchers.IO) {
            val k = "$itemId/$mediaSourceId/$index"
            if (key == k) return@withContext lines.isNotEmpty()
            val base = api.baseUrl?.trimEnd('/') ?: return@withContext false
            try {
                val url = java.net.URL("$base/Videos/$itemId/$mediaSourceId/Subtitles/$index/0/Stream.srt")
                val conn = url.openConnection() as java.net.HttpURLConnection
                conn.setRequestProperty("Authorization", "MediaBrowser Token=\"${api.accessToken}\"")
                conn.connectTimeout = 15_000
                conn.readTimeout = 30_000
                val bytes = conn.inputStream.use { it.readBytes() }
                val out = ArrayList<CuesWithTiming>()
                SubripParser().parse(bytes, SubtitleParser.OutputOptions.allCues()) { out.add(it) }
                lines = out.sortedBy { it.startTimeUs }
                key = k
                Timber.i("Subtitle shift: %s lines for %s", lines.size, k)
                lines.isNotEmpty()
            } catch (ex: Exception) {
                Timber.w(ex, "Subtitle shift: could not load %s", k)
                false
            }
        }

    /** The lines to show at [positionMs] with the subtitles moved by [delayMs] (positive: later) */
    fun cuesAt(
        positionMs: Long,
        delayMs: Long,
    ): List<Cue> {
        val t = (positionMs - delayMs) * 1000
        return lines
            .filter { it.startTimeUs <= t && (it.durationUs == androidx.media3.common.C.TIME_UNSET || t < it.endTimeUs) }
            .flatMap { it.cues }
    }
}
