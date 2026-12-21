@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.github.damontecres.wholphin.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.Button
import androidx.tv.material3.FilterChip
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.data.model.CollectionFolderFilter
import com.github.damontecres.wholphin.data.model.GetItemsFilter
import com.github.damontecres.wholphin.services.HomeSettingsService
import com.github.damontecres.wholphin.services.NavigationManager
import com.github.damontecres.wholphin.services.hilt.AuthOkHttpClient
import com.github.damontecres.wholphin.ui.launchIO
import com.github.damontecres.wholphin.ui.nav.Destination
import com.github.damontecres.wholphin.ui.toServerString
import com.github.damontecres.wholphin.util.WholphinDispatchers
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.decodeFromStream
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.CollectionType
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import timber.log.Timber
import java.util.UUID

/** One choice of a filter group as the server offers it */
@Serializable
data class FilterOption(
    val valor: String,
    val nombre: String = valor,
    val n: Int = 0,
)

@Serializable
data class FilterOptions(
    val duracion: List<FilterOption> = emptyList(),
    val genero: List<FilterOption> = emptyList(),
    val tema: List<FilterOption> = emptyList(),
    val decada: List<FilterOption> = emptyList(),
    val pais: List<FilterOption> = emptyList(),
    val idioma: List<FilterOption> = emptyList(),
    val premio: List<FilterOption> = emptyList(),
    val total: Int? = null,
    val anios: List<Int> = emptyList(),
    val notas: List<RatingSource> = emptyList(),
)

/** A rating source (FilmAffinity, IMDb, Rotten Tomatoes) and the minimums offered for it */
@Serializable
data class RatingSource(
    val valor: String,
    val nombre: String = valor,
    val n: Int = 0,
    val umbrales: List<Double> = emptyList(),
)

/** Library whose filter button opens this filter (given by the library's "Library" tab) */
data class PlusFilterTarget(
    val libraryId: UUID,
    val itemType: BaseItemKind,
    val collectionType: CollectionType,
    /** The button is on the results of this filter: it reopens it with what was chosen */
    val inResults: Boolean = false,
)

/**
 * What was chosen in each library's filter, while the app is open (Jaime 21-12): from the results,
 * the filter button opens the same filter with those options marked, to change or clear them.
 */
object PlusFilterMemory {
    private val saved = java.util.concurrent.ConcurrentHashMap<String, FilterState>()

    fun get(key: String): FilterState? = saved[key]

    fun put(
        key: String,
        state: FilterState,
    ) {
        saved[key] = state.copy(options = null, live = null, total = null, error = false)
    }
}

val LocalPlusFilter = androidx.compose.runtime.compositionLocalOf<PlusFilterTarget?> { null }

@Serializable
data class FilterResult(
    val ids: List<String> = emptyList(),
    val total: Int = 0,
)

private val FILTER_GROUPS =
    listOf(
        "duracion" to "Duración",
        "genero" to "Género",
        "tema" to "Temática",
        "decada" to "Década",
        "pais" to "Nacionalidad",
        "idioma" to "Idioma del audio",
        "premio" to "Premio ganado",
    )

data class FilterState(
    val options: FilterOptions? = null,
    val selected: Map<String, Set<String>> = emptyMap(),
    val awarded: String = "",
    val from: Int? = null,
    val to: Int? = null,
    val ratingSource: String = "fa",
    val ratingMin: Double? = null,
    val total: Int? = null,
    /** Counts with what is chosen in the other groups (live filter); null until known */
    val live: FilterOptions? = null,
    val error: Boolean = false,
)

@HiltViewModel(assistedFactory = FilterTabViewModel.Factory::class)
class FilterTabViewModel
    @AssistedInject
    constructor(
        @param:AuthOkHttpClient private val okHttpClient: OkHttpClient,
        private val api: ApiClient,
        val navigationManager: NavigationManager,
        @Assisted private val libraryId: UUID,
        @Assisted private val itemType: BaseItemKind,
    ) : ViewModel() {
        @AssistedFactory
        interface Factory {
            fun create(
                libraryId: UUID,
                itemType: BaseItemKind,
            ): FilterTabViewModel
        }

        private val _state = MutableStateFlow(FilterState())
        val state: StateFlow<FilterState> = _state
        private val type get() = if (itemType == BaseItemKind.SERIES) "Series" else "Movie"
        private var countJob: Job? = null

        private val memoryKey get() = "$libraryId-$type"

        init {
            PlusFilterMemory.get(memoryKey)?.let { saved -> _state.value = saved }
            viewModelScope.launch { _state.collect { PlusFilterMemory.put(memoryKey, it) } }
            viewModelScope.launchIO {
                val options = get<FilterOptions>("filter/options", listOf("type" to type))
                _state.update { it.copy(options = options, error = options == null) }
                recount()
            }
        }

        @OptIn(ExperimentalSerializationApi::class)
        private suspend inline fun <reified T> get(
            path: String,
            params: List<Pair<String, String>>,
        ): T? =
            withContext(WholphinDispatchers.IO) {
                val base = api.baseUrl?.trimEnd('/') ?: return@withContext null
                val url =
                    "$base/wholphin/$path".toHttpUrl().newBuilder().apply {
                        params.forEach { (k, v) -> addQueryParameter(k, v) }
                    }.build()
                try {
                    okHttpClient.newCall(Request(url)).execute().use { res ->
                        if (res.isSuccessful) HomeSettingsService.jsonParser.decodeFromStream<T>(res.body.byteStream()) else null
                    }
                } catch (ex: Exception) {
                    Timber.w(ex, "Filter: %s", path)
                    null
                }
            }

        private fun params(): List<Pair<String, String>> {
            val s = _state.value
            return buildList {
                add("type" to type)
                s.selected.forEach { (k, v) -> if (v.isNotEmpty()) add(k to v.joinToString(",")) }
                if (s.awarded.isNotEmpty()) add("premiada" to s.awarded)
                s.from?.let { add("desde" to it.toString()) }
                s.to?.let { add("hasta" to it.toString()) }
                s.ratingMin?.let {
                    add("nota_fuente" to s.ratingSource)
                    add("nota_min" to it.toString())
                }
            }
        }

        private fun recount() {
            countJob?.cancel()
            countJob =
                viewModelScope.launch {
                    delay(200)
                    // Live: each option counted with the rest applied; the ones that would give 0 go
                    val live = get<FilterOptions>("filter/options", params())
                    _state.update { it.copy(total = live?.total ?: it.total, live = live ?: it.live) }
                }
        }

        fun toggle(
            group: String,
            value: String,
        ) {
            _state.update {
                val cur = it.selected[group].orEmpty()
                it.copy(selected = it.selected + (group to (if (value in cur) cur - value else cur + value)))
            }
            recount()
        }

        fun setAwarded(value: String) {
            _state.update { it.copy(awarded = value) }
            recount()
        }

        fun stepYear(
            from: Boolean,
            delta: Int,
        ) {
            val years = _state.value.options?.anios.orEmpty()
            val min = years.firstOrNull() ?: 1900
            val max = years.lastOrNull() ?: 2100
            _state.update {
                if (from) {
                    it.copy(from = ((it.from ?: (min - delta)) + delta).coerceIn(min, max))
                } else {
                    it.copy(to = ((it.to ?: (max - delta)) + delta).coerceIn(min, max))
                }
            }
            recount()
        }

        fun setRatingSource(source: String) {
            _state.update { it.copy(ratingSource = source, ratingMin = null) }
            recount()
        }

        fun setRatingMin(min: Double?) {
            _state.update { it.copy(ratingMin = min) }
            recount()
        }

        val hasSelection: Boolean
            get() =
                _state.value.let { s ->
                    s.selected.values.any { it.isNotEmpty() } || s.awarded.isNotEmpty() || s.from != null || s.to != null || s.ratingMin != null
                }

        fun clear() {
            _state.update { FilterState(options = it.options) }
            recount()
        }

        /** Shows the results like a genre: the library's own grid with only those titles */
        fun showResults(
            collectionType: CollectionType,
            onShown: () -> Unit,
            inResults: Boolean = false,
        ) {
            if (!hasSelection) {
                onShown()
                // Cleared from the results: back to the whole library
                if (inResults) navigationManager.goBack()
                return
            }
            viewModelScope.launch {
                val r = get<FilterResult>("filter", params()) ?: return@launch
                val all = r.ids.mapNotNull { it.toUUIDOrNull() }
                if (all.isEmpty()) return@launch
                // Long lists go by ticket, a page at a time (see PlusIdLists)
                val ids = com.github.damontecres.wholphin.util.PlusIdLists.idsForFilter(all)
                onShown()
                // Changed from the results: the new results take the place of the old ones
                if (inResults) navigationManager.goBack()
                navigationManager.navigateTo(
                    Destination.FilteredCollection(
                        itemId = libraryId,
                        parentType = BaseItemKind.GENRE,
                        filter =
                            CollectionFolderFilter(
                                nameOverride = "Filtro: ${r.total} ${if (r.total == 1) "título" else "títulos"}",
                                filter = GetItemsFilter(ids = ids, includeItemTypes = listOf(itemType)),
                                useSavedLibraryDisplayInfo = true,
                                libraryDisplayInfoIdOverride = "${libraryId.toServerString()}_filter",
                            ),
                        recursive = true,
                        collectionType = collectionType,
                    ),
                )
            }
        }
    }

/**
 * A library tab to pick titles in detail: duration (10-minute bands), genre, theme, years or
 * decades, country and awards, each group combined with the others. The server does the search
 * (/wholphin/filter); the results open like a genre.
 */
@Composable
fun FilterTab(
    libraryId: UUID,
    itemType: BaseItemKind,
    collectionType: CollectionType,
    modifier: Modifier = Modifier,
    onNativeFilters: (() -> Unit)? = null,
    onShown: () -> Unit = {},
    inResults: Boolean = false,
    viewModel: FilterTabViewModel =
        hiltViewModel<FilterTabViewModel, FilterTabViewModel.Factory>(
            key = "filter_$libraryId",
            creationCallback = { it.create(libraryId, itemType) },
        ),
) {
    val state by viewModel.state.collectAsState()
    val options = state.options
    if (options == null) {
        if (state.error) Text("No se pudo cargar el filtro.", modifier = modifier.padding(32.dp)) else LoadingPage(modifier)
        return
    }
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 32.dp, vertical = 16.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                val first = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
                androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
                Button(
                    onClick = { viewModel.showResults(collectionType, onShown, inResults) },
                    modifier = Modifier.focusRequester(first),
                ) {
                    Text(state.total?.let { "Ver $it ${if (it == 1) "título" else "títulos"}" } ?: "Ver resultados")
                }
                Button(onClick = viewModel::clear) { Text("Limpiar") }
                if (onNativeFilters != null) {
                    Button(onClick = onNativeFilters) { Text("Vistas, favoritas y más…") }
                }
            }
        }
        FILTER_GROUPS.forEach { (key, title) ->
            val list =
                when (key) {
                    "duracion" -> options.duracion
                    "genero" -> options.genero
                    "tema" -> options.tema
                    "decada" -> options.decada
                    "pais" -> options.pais
                    "idioma" -> options.idioma
                    else -> options.premio
                }
            // Live filter: counts with the rest applied; options that would give 0 are hidden
            // (unless chosen, so they can be unchosen)
            val liveList =
                state.live?.let { live ->
                    val counts =
                        when (key) {
                            "duracion" -> live.duracion
                            "genero" -> live.genero
                            "tema" -> live.tema
                            "decada" -> live.decada
                            "pais" -> live.pais
                            "idioma" -> live.idioma
                            else -> live.premio
                        }.associate { it.valor.lowercase() to it.n }
                    list.mapNotNull { o ->
                        val n = counts[o.valor.lowercase()] ?: 0
                        if (n == 0 && o.valor !in state.selected[key].orEmpty()) null else o.copy(n = n)
                    }
                } ?: list
            item(key = key) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    if (key == "decada") {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            YearStepper("Desde", state.from, onStep = { viewModel.stepYear(true, it) })
                            YearStepper("Hasta", state.to, onStep = { viewModel.stepYear(false, it) })
                        }
                    }
                    if (key == "premio") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf("" to "Todas", "si" to "Premiadas", "no" to "Sin premios")) { (v, label) ->
                                FilterChip(selected = state.awarded == v, onClick = { viewModel.setAwarded(v) }) { Text(label) }
                            }
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        items(liveList, key = { it.valor }) { o ->
                            FilterChip(
                                selected = o.valor in state.selected[key].orEmpty(),
                                onClick = { viewModel.toggle(key, o.valor) },
                            ) { Text("${o.nombre} (${o.n})") }
                        }
                    }
                }
            }
        }
        if (options.notas.isNotEmpty()) {
            item(key = "notas") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Puntuación", style = MaterialTheme.typography.titleMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(options.notas, key = { it.valor }) { src ->
                            FilterChip(
                                selected = state.ratingSource == src.valor,
                                onClick = { viewModel.setRatingSource(src.valor) },
                            ) { Text(src.nombre) }
                        }
                    }
                    val source = options.notas.firstOrNull { it.valor == state.ratingSource }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(selected = state.ratingMin == null, onClick = { viewModel.setRatingMin(null) }) { Text("Cualquiera") }
                        }
                        items(source?.umbrales.orEmpty()) { u ->
                            val label =
                                if (state.ratingSource == "rt") {
                                    "${u.toInt()} % o más"
                                } else {
                                    (if (u % 1.0 == 0.0) u.toInt().toString() else u.toString().replace('.', ',')) + " o más"
                                }
                            FilterChip(selected = state.ratingMin == u, onClick = { viewModel.setRatingMin(u) }) { Text(label) }
                        }
                    }
                }
            }
        }
    }
}

/**
 * What the library's filter button opens on movies and shows: this filter, as a panel over the
 * library. "Views, favourites and more…" opens Jellyfin's own filters instead.
 */
@Composable
fun PlusFilterDialog(
    target: PlusFilterTarget,
    onDismiss: () -> Unit,
    onNativeFilters: () -> Unit,
) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier =
                Modifier
                    .fillMaxWidth(.9f)
                    .fillMaxHeight(.92f),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
            colors = androidx.tv.material3.SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column {
                Text(
                    "Filtrar",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(start = 32.dp, top = 20.dp),
                )
                FilterTab(
                    libraryId = target.libraryId,
                    itemType = target.itemType,
                    collectionType = target.collectionType,
                    onNativeFilters = onNativeFilters,
                    onShown = onDismiss,
                    inResults = target.inResults,
                )
            }
        }
    }
}

/** "From 1995": left/right change the year while focused */
@Composable
private fun YearStepper(
    label: String,
    year: Int?,
    onStep: (Int) -> Unit,
) {
    Surface(
        onClick = {},
        modifier =
            Modifier.onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) {
                    false
                } else {
                    when (e.key) {
                        Key.DirectionLeft -> {
                            onStep(-1)
                            true
                        }

                        Key.DirectionRight -> {
                            onStep(1)
                            true
                        }

                        else -> false
                    }
                }
            },
    ) {
        Text("‹ $label ${year ?: "—"} ›", modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
    }
}
