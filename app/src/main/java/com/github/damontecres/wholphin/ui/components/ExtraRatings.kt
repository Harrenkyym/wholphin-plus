package com.github.damontecres.wholphin.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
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
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.services.ExtraRating
import com.github.damontecres.wholphin.services.ExtraRatingsApi
import com.github.damontecres.wholphin.ui.launchIO
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

@HiltViewModel(assistedFactory = ExtraRatingsViewModel.Factory::class)
class ExtraRatingsViewModel
    @AssistedInject
    constructor(
        private val extraRatingsApi: ExtraRatingsApi,
        @Assisted private val itemId: UUID,
    ) : ViewModel() {
        @AssistedFactory
        interface Factory {
            fun create(itemId: UUID): ExtraRatingsViewModel
        }

        private val _ratings = MutableStateFlow<List<ExtraRating>>(emptyList())
        val ratings: StateFlow<List<ExtraRating>> = _ratings

        init {
            viewModelScope.launchIO {
                _ratings.value = runCatching { extraRatingsApi.fetchExtraRatings(itemId) }.getOrDefault(emptyList())
            }
        }
    }

/**
 * The item's quick details followed by the extra ratings the server offers for it (e.g. the
 * FilmAffinity rating next to the star and the tomato). Without them it is just the quick details.
 */
@Composable
fun QuickDetailsWithExtraRatings(
    itemId: UUID,
    details: com.github.damontecres.wholphin.data.model.QuickDetailsData?,
    timeRemaining: kotlin.time.Duration?,
    modifier: Modifier = Modifier,
    viewModel: ExtraRatingsViewModel =
        hiltViewModel<ExtraRatingsViewModel, ExtraRatingsViewModel.Factory>(
            key = "ratings_$itemId",
            creationCallback = { it.create(itemId) },
        ),
    extrasViewModel: ItemExtrasViewModel =
        hiltViewModel<ItemExtrasViewModel, ItemExtrasViewModel.Factory>(
            key = "extras_$itemId",
            creationCallback = { it.create(itemId) },
        ),
) {
    val ratings by viewModel.ratings.collectAsState()
    val extras by extrasViewModel.extras.collectAsState()
    // The countries, with their flag, right after the year: "1976 • 🇺🇸 Estados Unidos • 2h"
    val countries =
        extras.countries.mapIndexed { i, c -> listOf(extras.flags.getOrNull(i).orEmpty(), c).filter { it.isNotBlank() }.joinToString(" ") }
    val dot = "  \u2022  "
    val withCountries =
        details?.let { d ->
            if (countries.isEmpty()) {
                d
            } else {
                val basic = d.basic
                val cut = basic.text.indexOf(dot)
                d.copy(
                    basic =
                        buildAnnotatedString {
                            if (cut > 0) {
                                append(basic.subSequence(0, cut))
                                append(dot + countries.joinToString(" · "))
                                append(basic.subSequence(cut, basic.length))
                            } else {
                                append(basic)
                                append(dot + countries.joinToString(" · "))
                            }
                        },
                )
            }
        }
    val style = MaterialTheme.typography.titleSmall
    val inline = rememberQuickDetailsContentMap(style)
    // One text that wraps (never cut): year, countries, runtime, FA, IMDb's star, tomato, ends at
    val text =
        buildAnnotatedString {
            withCountries?.let { append(it.basic) }
            ratings.forEach { r ->
                append("  •  ")
                withStyle(SpanStyle(color = Color(0xFFF5C518), fontWeight = FontWeight.Bold)) { append(r.short) }
                append(" " + "%.1f".format(r.value).replace('.', ','))
            }
            details?.communityRating?.let { append(it) }
            details?.criticRating?.let { append(it) }
            if (timeRemaining != null) {
                append(
                    "  •  Termina a las " +
                        java.time.LocalTime
                            .now()
                            .plusSeconds(timeRemaining.inWholeSeconds)
                            .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")),
                )
            }
        }
    Text(text, style = style, inlineContent = inline, modifier = modifier)
}

@HiltViewModel(assistedFactory = ItemExtrasViewModel.Factory::class)
class ItemExtrasViewModel
    @AssistedInject
    constructor(
        private val itemExtrasApi: com.github.damontecres.wholphin.services.ItemExtrasApi,
        @Assisted private val itemId: UUID,
    ) : ViewModel() {
        @AssistedFactory
        interface Factory {
            fun create(itemId: UUID): ItemExtrasViewModel
        }

        private val _extras = MutableStateFlow(com.github.damontecres.wholphin.services.ItemExtras())
        val extras: StateFlow<com.github.damontecres.wholphin.services.ItemExtras> = _extras

        init {
            viewModelScope.launchIO { _extras.value = itemExtrasApi.fetch(itemId) }
        }
    }

/**
 * Under the genres, with their same look: the item's themes (e.g. FilmAffinity subgenres) and
 * countries, as the server offers them. Nothing if the server has none.
 */
@Composable
fun ThemesAndCountries(
    itemId: UUID,
    modifier: Modifier = Modifier,
    viewModel: ItemExtrasViewModel =
        hiltViewModel<ItemExtrasViewModel, ItemExtrasViewModel.Factory>(
            key = "extras_$itemId",
            creationCallback = { it.create(itemId) },
        ),
) {
    // The countries now go right after the year (QuickDetailsWithExtraRatings)
}

/** "Drama · Comedia | Navidad · Familia": the genres, then the themes after a bar */
@Composable
fun GenresAndThemes(
    itemId: UUID,
    genres: List<String>?,
    modifier: Modifier = Modifier,
    viewModel: ItemExtrasViewModel =
        hiltViewModel<ItemExtrasViewModel, ItemExtrasViewModel.Factory>(
            key = "extras_$itemId",
            creationCallback = { it.create(itemId) },
        ),
) {
    val extras by viewModel.extras.collectAsState()
    val text =
        listOf(genres.orEmpty().joinToString(" · "), extras.themes.joinToString(" · "))
            .filter { it.isNotBlank() }
            .joinToString("  |  ")
    if (text.isNotBlank()) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = modifier,
        )
    }
}

/** After the overview: Dirección, Guion, Música, Fotografía (what the server knows) */
@Composable
fun CrewLines(
    itemId: UUID,
    modifier: Modifier = Modifier,
    viewModel: ItemExtrasViewModel =
        hiltViewModel<ItemExtrasViewModel, ItemExtrasViewModel.Factory>(
            key = "extras_$itemId",
            creationCallback = { it.create(itemId) },
        ),
) {
    val extras by viewModel.extras.collectAsState()
    val lines =
        listOf("direccion" to "Dirección", "guion" to "Guion", "musica" to "Música", "fotografia" to "Fotografía")
            .mapNotNull { (k, label) -> extras.crew[k]?.takeIf { it.isNotEmpty() }?.let { label to it.joinToString(" · ") } }
    if (lines.isEmpty()) return
    androidx.compose.foundation.layout.Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier,
    ) {
        lines.forEach { (label, names) ->
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(label) }
                    append("  ")
                    append(names)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
    }
}
