package com.github.damontecres.wholphin.ui.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.services.HomeSettingsService
import com.github.damontecres.wholphin.ui.components.rememberQuickDetailsContentMap
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.decodeFromStream
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.model.api.BaseItemKind
import timber.log.Timber
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlin.time.Duration

/**
 * Wholphin+: what the server knows about a title beyond Jellyfin (/wholphin/details/{id}):
 * countries with their flag, FilmAffinity rating, the main award, genres, themes, direction and cast.
 * The home hero and the header above any row show it the same way.
 */
@Serializable
data class PlusItemInfo(
    @SerialName("temas") val themes: List<String> = emptyList(),
    @SerialName("paises") val countries: List<String> = emptyList(),
    @SerialName("banderas") val flags: List<String> = emptyList(),
    @SerialName("generos") val genres: List<String> = emptyList(),
    @SerialName("nota_fa") val faRating: Double? = null,
    /** The real IMDb rating: Jellyfin's community rating is FilmAffinity's */
    @SerialName("nota_imdb") val imdbRating: Double? = null,
    @SerialName("destacado") val highlight: String? = null,
    @SerialName("reparto") val cast: List<String> = emptyList(),
    @SerialName("equipo") val crew: Map<String, List<String>> = emptyMap(),
    /** No Spanish audio and an original version that isn't Spanish */
    @SerialName("solo_vo") val onlyOriginal: Boolean = false,
    @SerialName("tipo") val kind: String? = null,
) {
    val countriesWithFlags: List<String>
        get() = countries.mapIndexed { i, c -> listOf(flags.getOrNull(i).orEmpty(), c).filter { it.isNotBlank() }.joinToString(" ") }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface PlusItemInfoEntryPoint {
    @com.github.damontecres.wholphin.services.hilt.AuthOkHttpClient
    fun okHttpClient(): OkHttpClient

    fun apiClient(): ApiClient
}

object PlusItemInfoCache {
    private val cache =
        object : LinkedHashMap<UUID, PlusItemInfo>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<UUID, PlusItemInfo>?) = size > 300
        }

    @OptIn(ExperimentalSerializationApi::class)
    suspend fun get(
        okHttpClient: OkHttpClient,
        api: ApiClient,
        id: UUID,
    ): PlusItemInfo? {
        synchronized(cache) { cache[id] }?.let { return it }
        val base = api.baseUrl?.trimEnd('/') ?: return null
        return withContext(Dispatchers.IO) {
            try {
                val url = "$base/wholphin/details/" + id.toString().replace("-", "")
                okHttpClient.newCall(Request.Builder().url(url).build()).execute().use { res ->
                    if (!res.isSuccessful) return@withContext null
                    HomeSettingsService.jsonParser.decodeFromStream<PlusItemInfo>(res.body.byteStream())
                }
            } catch (ex: Exception) {
                Timber.w(ex, "Item info %s", id)
                null
            }?.also { synchronized(cache) { cache[id] = it } }
        }
    }
}

/** The server's info for a movie or show (null meanwhile, or for anything else) */
@Composable
fun rememberPlusItemInfo(item: BaseItem?): PlusItemInfo? {
    val context = LocalContext.current
    val id = item?.id?.takeIf { item.type == BaseItemKind.MOVIE || item.type == BaseItemKind.SERIES }
    val info by produceState<PlusItemInfo?>(null, id) {
        value = null
        if (id != null) {
            val ep = EntryPointAccessors.fromApplication(context.applicationContext, PlusItemInfoEntryPoint::class.java)
            value = PlusItemInfoCache.get(ep.okHttpClient(), ep.apiClient(), id)
        }
    }
    return info
}

private val Gold = Color(0xFFF5C518)
private const val DOT = "  •  "

/**
 * "1976 • 🇺🇸 Estados Unidos • 2h • FA 7,8 • 7,8★ • 93%🍅 • Termina a las 19:17", then
 * "Drama · Comedia | Navidad · Familia" and the main award. No age rating. Lines wrap, never cut.
 */
@Composable
fun PlusInfoTop(
    item: BaseItem?,
    countries: List<String>,
    faRating: Double?,
    genres: List<String>,
    themes: List<String>,
    highlight: String?,
    onlyOriginal: Boolean = false,
    kind: String? = null,
    imdbRating: Double? = null,
) {
    val details = item?.ui?.quickDetails
    val style = MaterialTheme.typography.titleSmall
    val inline = rememberPlusRatingsContentMap(style)
    if (details != null) {
        val basic = details.basic
        val cut = basic.text.indexOf(DOT)
        val text =
            buildAnnotatedString {
                if (cut > 0 && countries.isNotEmpty()) {
                    append(basic.subSequence(0, cut))
                    append(DOT + countries.joinToString(" · "))
                    append(basic.subSequence(cut, basic.length))
                } else {
                    append(basic)
                    if (countries.isNotEmpty()) append(DOT + countries.joinToString(" · "))
                }
                appendPlusRatings(faRating, imdbRating?.toFloat(), item.data.criticRating)
                endsAt(item)?.let { append(DOT + it) }
            }
        Text(text, style = style, inlineContent = inline)
    }
    val genresThemes =
        // Only genres and themes (Jaime: the kind of title doesn't go here)
        listOf(genres.joinToString(" · "), themes.joinToString(" · "))
            .filter { it.isNotBlank() }
            .joinToString("  |  ")
    if (genresThemes.isNotBlank()) {
        Text(genresThemes, style = MaterialTheme.typography.bodyMedium)
    }
    // On one line: each on its own left no room for the overview (it was cut in half)
    androidx.compose.foundation.layout.Row(
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        if (onlyOriginal) PlusOnlyOriginalBadge()
        highlight?.takeIf { it.isNotBlank() }?.let {
            Text("🏆 $it", style = MaterialTheme.typography.titleSmall, color = Gold, fontWeight = FontWeight.Bold)
        }
    }
}

/** "Dirección: … Reparto: …" (wraps, never cut) */
@Composable
fun PlusCrewLine(
    directors: List<String>,
    cast: List<String>,
) {
    if (directors.isEmpty() && cast.isEmpty()) return
    Text(
        buildAnnotatedString {
            if (directors.isNotEmpty()) {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("Dirección: ") }
                append(directors.joinToString(" · "))
            }
            if (directors.isNotEmpty() && cast.isNotEmpty()) append("     ")
            if (cast.isNotEmpty()) {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("Reparto: ") }
                append(cast.joinToString(" · "))
            }
        },
        style = MaterialTheme.typography.bodySmall,
    )
}

/** "Termina a las 19:17" for a movie (what is left of it, from now) */
private fun endsAt(item: BaseItem): String? {
    if (item.type != BaseItemKind.MOVIE) return null
    val left: Duration = item.timeRemainingOrRuntime ?: return null
    // Non-breaking spaces: it wraps as a whole, never split
    return "Termina\u00A0a\u00A0las\u00A0" + LocalTime.now().plusSeconds(left.inWholeSeconds).format(DateTimeFormatter.ofPattern("HH:mm"))
}

/** The header above a row for a movie or show, like the hero's info (no buttons) */
@Composable
fun PlusRowHeaderInfo(
    item: BaseItem,
    info: PlusItemInfo,
) {
    PlusInfoTop(
        item = item,
        countries = info.countriesWithFlags.take(2),
        faRating = info.faRating,
        imdbRating = info.imdbRating,
        genres = info.genres,
        themes = info.themes.take(3),
        highlight = info.highlight,
        onlyOriginal = info.onlyOriginal,
        kind = info.kind,
    )
}
