package com.github.damontecres.wholphin.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.services.HomeSettingsService
import com.github.damontecres.wholphin.services.NavigationManager
import com.github.damontecres.wholphin.services.hilt.AuthOkHttpClient
import com.github.damontecres.wholphin.ui.launchIO
import com.github.damontecres.wholphin.ui.nav.Destination
import com.github.damontecres.wholphin.util.WholphinDispatchers
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.decodeFromStream
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import timber.log.Timber
import java.util.UUID

/** Main awards first, like FilmAffinity; the rest keep the server's order */
private val PERSON_AWARD_ORDER =
    listOf(
        "Óscar", "Globos de Oro", "BAFTA", "César", "Goya", "Premios del Cine Europeo",
        "Festival de Cannes", "Festival de Venecia", "Berlinale", "Festival de San Sebastián",
    )
private const val PERSON_AWARD_LINES = 6
private val AwardGold = Color(0xFFD4AF37)

@Serializable
data class PersonAwardsDto(
    @SerialName("Premios") val awards: List<PersonAwardDto> = emptyList(),
)

@Serializable
data class PersonAwardDto(
    @SerialName("Nombre") val name: String,
    @SerialName("Edicion") val edition: String = "",
    @SerialName("Categoria") val category: String = "",
    @SerialName("Ganadora") val won: Boolean = false,
    @SerialName("Obra") val work: String? = null,
    @SerialName("ObraId") val workId: String? = null,
)

/** One line: one award and edition, e.g. "1993 Óscar: Mejor dirección (Sin perdón). 2 nominaciones" */
data class PersonAwardLine(
    val name: String,
    val edition: String,
    val won: List<PersonAwardDto>,
    val nominated: List<PersonAwardDto>,
    val workId: UUID?,
)

data class PersonAwardsBlock(
    val wins: Int,
    val nominations: Int,
    val lines: List<PersonAwardLine>,
)

@HiltViewModel(assistedFactory = PersonAwardsViewModel.Factory::class)
class PersonAwardsViewModel
    @AssistedInject
    constructor(
        @param:AuthOkHttpClient private val okHttpClient: OkHttpClient,
        private val api: ApiClient,
        val navigationManager: NavigationManager,
        @Assisted private val personId: UUID,
    ) : ViewModel() {
        @AssistedFactory
        interface Factory {
            fun create(personId: UUID): PersonAwardsViewModel
        }

        private val _block = MutableStateFlow<PersonAwardsBlock?>(null)
        val block: StateFlow<PersonAwardsBlock?> = _block

        init {
            viewModelScope.launchIO {
                val awards = fetch().takeIf { it.isNotEmpty() } ?: return@launchIO
                val groups = LinkedHashMap<Pair<String, String>, MutableList<PersonAwardDto>>()
                awards.forEach { groups.getOrPut(it.name to it.edition) { mutableListOf() }.add(it) }
                val lines =
                    groups.entries
                        .mapIndexed { pos, (key, list) ->
                            val won = list.filter { it.won }
                            val work = (won.singleOrNull() ?: list.singleOrNull())?.workId?.toUUIDOrNull()
                            Triple(pos, key, PersonAwardLine(key.first, key.second, won, list.filter { !it.won }, work))
                        }.sortedWith(
                            compareBy<Triple<Int, Pair<String, String>, PersonAwardLine>>(
                                { PERSON_AWARD_ORDER.indexOf(it.second.first).let { i -> if (i < 0) PERSON_AWARD_ORDER.size else i } },
                                { if (PERSON_AWARD_ORDER.contains(it.second.first)) it.second.second else "" },
                                { it.first },
                            ),
                        ).map { it.third }
                _block.value = PersonAwardsBlock(awards.count { it.won }, awards.size, lines)
            }
        }

        @OptIn(ExperimentalSerializationApi::class)
        private suspend fun fetch(): List<PersonAwardDto> =
            withContext(WholphinDispatchers.IO) {
                val base = api.baseUrl?.trimEnd('/') ?: return@withContext emptyList()
                val id = personId.toString().replace("-", "")
                try {
                    okHttpClient.newCall(Request("$base/Premios/Personas/$id".toHttpUrl())).execute().use { res ->
                        if (res.isSuccessful) {
                            HomeSettingsService.jsonParser.decodeFromStream<PersonAwardsDto>(res.body.byteStream()).awards
                        } else {
                            emptyList()
                        }
                    }
                } catch (ex: Exception) {
                    Timber.w(ex, "Could not fetch person awards")
                    emptyList()
                }
            }

        fun open(line: PersonAwardLine) {
            line.workId?.let { navigationManager.navigateTo(Destination.MediaItem(it, BaseItemKind.MOVIE)) }
        }
    }

private fun countText(
    n: Int,
    one: String,
    many: String,
) = "$n " + if (n == 1) one else many

/**
 * A person's awards and nominations (from a server awards plugin at /Premios/Personas/{id}), one
 * line per award and edition with the work in brackets, before their filmography. Shows nothing
 * if the server has no such plugin or the person has no awards.
 */
@Composable
fun PersonAwards(
    personId: UUID,
    modifier: Modifier = Modifier,
    viewModel: PersonAwardsViewModel =
        hiltViewModel<PersonAwardsViewModel, PersonAwardsViewModel.Factory>(
            key = "person_awards_$personId",
            creationCallback = { it.create(personId) },
        ),
) {
    val block by viewModel.block.collectAsState()
    val b = block ?: return
    var showAll by remember(personId) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = modifier.padding(horizontal = 16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Premios y nominaciones", style = MaterialTheme.typography.titleLarge)
            Text(
                countText(b.wins, "premio", "premios") + " · " + countText(b.nominations, "nominación", "nominaciones"),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        (if (showAll) b.lines else b.lines.take(PERSON_AWARD_LINES)).forEach { line ->
            val text =
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = if (line.won.isNotEmpty()) AwardGold else Color.Unspecified)) {
                        append(line.name)
                    }
                    val total = line.won.size + line.nominated.size
                    fun cat(a: PersonAwardDto) = a.category + (a.work?.let { " ($it)" } ?: "")
                    when {
                        line.won.isNotEmpty() -> {
                            append(": " + line.won.joinToString(", ") { cat(it) })
                            if (total > line.won.size) append(". " + countText(total, "nominación", "nominaciones"))
                        }

                        total == 1 -> append(": nominación a " + cat(line.nominated.first()))

                        else -> append(": " + countText(total, "nominación", "nominaciones"))
                    }
                }
            Surface(
                onClick = { viewModel.open(line) },
                // Every line can take the focus (Jaime 21-12), with the same discreet frame as the
                // title's awards; the ones without a film in the library just do nothing
                shape = ClickableSurfaceDefaults.shape(MaterialTheme.shapes.small),
                colors = plusAwardColors(),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                border = plusAwardBorder(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                    Text(
                        line.edition,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        modifier = Modifier.width(56.dp),
                    )
                    Text(text, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (!showAll && b.lines.size > PERSON_AWARD_LINES) {
            // As wide as the lines: going down from the last one lands here, not on the filmography
            Surface(
                onClick = { showAll = true },
                shape = ClickableSurfaceDefaults.shape(MaterialTheme.shapes.small),
                colors = plusAwardColors(),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                border = plusAwardBorder(),
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            ) {
                Text(
                    "Ver todos (${b.lines.size})",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

/** The discreet focus of the awards lines: a soft highlight and a thin frame, no white band, no zoom */
@Composable
fun plusAwardColors() =
    ClickableSurfaceDefaults.colors(
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        focusedContainerColor = Color.White.copy(alpha = 0.12f),
        focusedContentColor = MaterialTheme.colorScheme.onSurface,
        disabledContainerColor = Color.Transparent,
    )

@Composable
fun plusAwardBorder() =
    ClickableSurfaceDefaults.border(
        focusedBorder =
            androidx.tv.material3.Border(
                androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.5f)),
            ),
    )
