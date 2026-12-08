@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.github.damontecres.wholphin.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Button
import androidx.tv.material3.FilterChip
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.services.HomeSettingsService
import com.github.damontecres.wholphin.ui.SlimItemFields
import com.github.damontecres.wholphin.ui.cards.GridCard
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.decodeFromStream
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import timber.log.Timber

@Serializable
private data class WhatToWatchDto(
    val ids: List<String> = emptyList(),
)

private val WITH = listOf("" to "Da igual", "solo" to "Solo", "pareja" to "En pareja", "familia" to "En familia")
private val TIME = listOf("" to "Da igual", "90" to "Menos de 1 h 30", "120" to "Hasta 2 h")
private val MOOD = listOf("" to "Lo que sea", "reir" to "Reír", "emocion" to "Emocionarme", "tension" to "Tensión", "clasico" to "Un clásico")

/** Up to [count] unwatched titles the server proposes (it gives candidates; watched ones go) */
@OptIn(ExperimentalSerializationApi::class)
private suspend fun propose(
    context: android.content.Context,
    params: List<Pair<String, String>>,
    count: Int,
): List<BaseItem> =
    withContext(Dispatchers.IO) {
        try {
            val ep = EntryPointAccessors.fromApplication(context.applicationContext, PlusItemInfoEntryPoint::class.java)
            val api = ep.apiClient()
            val base = api.baseUrl?.trimEnd('/') ?: return@withContext emptyList()
            val url =
                "$base/wholphin/whattowatch".toHttpUrl().newBuilder().apply {
                    params.forEach { (k, v) -> if (v.isNotEmpty()) addQueryParameter(k, v) }
                }.build()
            val ids =
                ep.okHttpClient().newCall(Request(url)).execute().use { res ->
                    if (res.isSuccessful) HomeSettingsService.jsonParser.decodeFromStream<WhatToWatchDto>(res.body.byteStream()).ids else emptyList()
                }.mapNotNull { it.toUUIDOrNull() }
            if (ids.isEmpty()) return@withContext emptyList()
            val unwatched =
                api.libraryApi
                    .getItems(GetItemsRequest(ids = ids, isPlayed = false, fields = SlimItemFields))
                    .content.items
                    .associateBy { it.id }
            ids.mapNotNull { unwatched[it] }.take(count).map { BaseItem(it) }
        } catch (ex: Exception) {
            Timber.w(ex, "What to watch")
            emptyList()
        }
    }

/**
 * Wholphin+: "¿Qué vemos?". Three one-touch questions (with whom, how long, what mood) give five
 * unwatched, well rated movies; "Sorpréndeme" goes straight to one at random (FilmAffinity 7+).
 */
@Composable
fun WhatToWatchDialog(
    onDismiss: () -> Unit,
    onOpen: (BaseItem) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var company by remember { mutableStateOf("") }
    var time by remember { mutableStateOf("") }
    var mood by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<BaseItem>?>(null) }
    var busy by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth(.85f),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(28.dp),
            ) {
                Text("¿Qué vemos?", style = MaterialTheme.typography.headlineSmall)
                @Composable
                fun Question(
                    title: String,
                    options: List<Pair<String, String>>,
                    value: String,
                    onValue: (String) -> Unit,
                    modifier: Modifier = Modifier,
                ) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
                        options.forEach { (v, label) ->
                            FilterChip(selected = value == v, onClick = {
                                onValue(v)
                                results = null
                            }) { Text(label) }
                        }
                    }
                }
                // "Sorpréndeme" first: one at random, no questions
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Button(enabled = !busy, modifier = Modifier.focusRequester(first), onClick = {
                        busy = true
                        scope.launch {
                            val one = propose(context, listOf("sorpresa" to "1"), 1).firstOrNull()
                            busy = false
                            if (one != null) {
                                onDismiss()
                                onOpen(one)
                            } else {
                                results = emptyList()
                            }
                        }
                    }) { Text("Sorpréndeme") }
                    Text("Una al azar, con nota de 7 o más", style = MaterialTheme.typography.bodyMedium)
                }
                Text("O dime qué te apetece:", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
                Question("¿Con quién?", WITH, company, { company = it })
                Question("¿Cuánto tiempo?", TIME, time, { time = it })
                Question("¿Qué te apetece?", MOOD, mood, { mood = it })
                // The result of the answers
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(enabled = !busy, onClick = {
                        busy = true
                        scope.launch {
                            results = propose(context, listOf("con" to company, "tiempo" to time, "apetece" to mood), 5)
                            busy = false
                        }
                    }) { Text(if (busy) "Buscando…" else "Ver 5 propuestas con esto") }
                }
                results?.let { list ->
                    if (list.isEmpty()) {
                        Text("No hay ninguna sin ver con eso. Prueba a cambiar alguna respuesta.")
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            list.forEach { item ->
                                // A real poster (vertical), whatever the card settings say
                                val posterUrl =
                                    remember(item.id) {
                                        val ep = EntryPointAccessors.fromApplication(context.applicationContext, PlusItemInfoEntryPoint::class.java)
                                        ep.apiClient().baseUrl?.trimEnd('/') + "/Items/" + item.id + "/Images/Primary?fillWidth=300&quality=90"
                                    }
                                androidx.tv.material3.Surface(
                                    onClick = {
                                        onDismiss()
                                        onOpen(item)
                                    },
                                    shape = androidx.tv.material3.ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                                    modifier = Modifier.width(130.dp),
                                ) {
                                    Column {
                                        coil3.compose.AsyncImage(
                                            model = posterUrl,
                                            contentDescription = item.title,
                                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                            modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f),
                                        )
                                        Text(
                                            item.title ?: "",
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 2,
                                            modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 6.dp),
                                        )
                                        // As in the library: flag, year and FilmAffinity rating
                                        val info = rememberPlusItemInfo(item)
                                        val line =
                                            listOfNotNull(
                                                info?.flags?.firstOrNull()?.takeIf { it.isNotBlank() },
                                                item.data.productionYear?.toString(),
                                            ).joinToString(" ") +
                                                (info?.faRating?.let { " · " + "%.1f".format(it).replace('.', ',') } ?: "")
                                        Text(
                                            line,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                                            modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 6.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
