package com.github.damontecres.wholphin.ui.components

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.times
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.damontecres.wholphin.data.ServerRepository
import com.github.damontecres.wholphin.data.model.CollectionFolderFilter
import com.github.damontecres.wholphin.data.model.GetItemsFilter
import com.github.damontecres.wholphin.services.ImageUrlService
import com.github.damontecres.wholphin.services.NavigationManager
import com.github.damontecres.wholphin.services.ServerThemesApi
import com.github.damontecres.wholphin.ui.OneTimeLaunchedEffect
import com.github.damontecres.wholphin.ui.cards.GenreCard
import com.github.damontecres.wholphin.ui.detail.CardGrid
import com.github.damontecres.wholphin.ui.launchIO
import com.github.damontecres.wholphin.ui.nav.Destination
import com.github.damontecres.wholphin.ui.tryRequestFocus
import com.github.damontecres.wholphin.ui.toServerString
import com.github.damontecres.wholphin.util.DataLoadingState
import com.github.damontecres.wholphin.util.GetItemsRequestHandler
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.CollectionType
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import timber.log.Timber
import java.util.UUID

/** A theme of a library tab: its name and the ids of its titles (best first) */
data class LibraryTheme(
    val card: Genre,
    val ids: List<UUID>,
)

@HiltViewModel(assistedFactory = ThemeViewModel.Factory::class)
class ThemeViewModel
    @AssistedInject
    constructor(
        private val api: ApiClient,
        private val serverThemesApi: ServerThemesApi,
        private val imageUrlService: ImageUrlService,
        private val serverRepository: ServerRepository,
        val navigationManager: NavigationManager,
        @Assisted private val libraryId: UUID,
        @Assisted private val itemType: BaseItemKind,
    ) : ViewModel() {
        @AssistedFactory
        interface Factory {
            fun create(
                libraryId: UUID,
                itemType: BaseItemKind,
            ): ThemeViewModel
        }

        private val _state = MutableStateFlow<DataLoadingState<List<LibraryTheme>>>(DataLoadingState.Pending)
        val state: StateFlow<DataLoadingState<List<LibraryTheme>>> = _state

        fun init(cardWidthPx: Int) {
            _state.value = DataLoadingState.Loading
            viewModelScope.launchIO {
                try {
                    val type = if (itemType == BaseItemKind.SERIES) "Series" else "Movie"
                    val themes =
                        serverThemesApi.fetchThemes(type).mapNotNull { t ->
                            val ids = t.ids.mapNotNull { it.toUUIDOrNull() }
                            if (ids.isEmpty()) {
                                null
                            } else {
                                LibraryTheme(Genre(UUID.nameUUIDFromBytes(t.name.toByteArray()), t.name, null), ids)
                            }
                        }
                    _state.value = DataLoadingState.Success(themes)

                    // Each card shows the backdrop of the theme's best title
                    val firsts = themes.map { it.ids.first() }.distinct()
                    val urls =
                        firsts
                            .chunked(100)
                            .flatMap { chunk ->
                                GetItemsRequestHandler
                                    .execute(
                                        api,
                                        GetItemsRequest(
                                            userId = serverRepository.currentUser?.id,
                                            ids = chunk,
                                            imageTypes = listOf(ImageType.BACKDROP),
                                            enableTotalRecordCount = false,
                                        ),
                                    ).content.items
                            }.associate {
                                it.id to
                                    imageUrlService.getItemImageUrl(
                                        itemId = it.id,
                                        itemType = it.type,
                                        seriesId = null,
                                        useSeriesForPrimary = true,
                                        imageType = ImageType.BACKDROP,
                                        imageTags = it.imageTags.orEmpty(),
                                        fillWidth = cardWidthPx,
                                        backdropTags = it.backdropImageTags.orEmpty(),
                                    )
                            }
                    _state.update {
                        DataLoadingState.Success(
                            themes.map { t -> t.copy(card = t.card.copy(imageUrl = urls[t.ids.first()])) },
                        )
                    }
                } catch (ex: Exception) {
                    Timber.e(ex, "Error fetching themes")
                    _state.value = DataLoadingState.Error(ex)
                }
            }
        }

        /** Opens the theme like a genre: the library's own grid (sorting, filters…) with only its titles */
        fun open(
            theme: LibraryTheme,
            libraryName: String?,
            collectionType: CollectionType,
        ) {
            navigationManager.navigateTo(
                Destination.FilteredCollection(
                    itemId = libraryId,
                    parentType = BaseItemKind.GENRE,
                    filter =
                        CollectionFolderFilter(
                            nameOverride = listOfNotNull(theme.card.name, libraryName).joinToString(" "),
                            filter = GetItemsFilter(ids = com.github.damontecres.wholphin.util.PlusIdLists.idsForFilter(theme.ids), includeItemTypes = listOf(itemType)),
                            useSavedLibraryDisplayInfo = true,
                            libraryDisplayInfoIdOverride = "${libraryId.toServerString()}_theme_${theme.card.id}",
                        ),
                    recursive = true,
                    collectionType = collectionType,
                ),
            )
        }
    }

/**
 * A library tab with the themes the server offers (e.g. FilmAffinity subgenres such as
 * "Christmas" or "Sport"), shown like the genres grid. Choosing one shows its titles.
 */
@Composable
fun ThemeCardGrid(
    libraryId: UUID,
    libraryName: String?,
    itemType: BaseItemKind,
    collectionType: CollectionType,
    modifier: Modifier = Modifier,
    viewModel: ThemeViewModel =
        hiltViewModel<ThemeViewModel, ThemeViewModel.Factory>(
            creationCallback = { it.create(libraryId, itemType) },
        ),
) {
    val columns = 4
    val spacing = 16.dp
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val cardWidthPx =
        remember(density) {
            with(density) {
                (configuration.screenWidthDp.dp - (2 * 16.dp + 3 * spacing)).div(columns).roundToPx()
            }
        }
    OneTimeLaunchedEffect { viewModel.init(cardWidthPx) }
    val state by viewModel.state.collectAsState()
    val gridFocusRequester = remember { FocusRequester() }
    when (val st = state) {
        DataLoadingState.Pending,
        DataLoadingState.Loading,
        -> LoadingPage(modifier.focusable())

        is DataLoadingState.Error -> ErrorMessage(st, modifier.focusable())

        is DataLoadingState.Success<List<LibraryTheme>> -> {
            val themes = st.data
            val cards = remember(themes) { themes.map { it.card } }
            Box(modifier = modifier) {
                LaunchedEffect(Unit) { gridFocusRequester.tryRequestFocus() }
                CardGrid(
                    pager = cards,
                    onClickItem = { index, _ -> themes.getOrNull(index)?.let { viewModel.open(it, libraryName, collectionType) } },
                    onLongClickItem = { _, _ -> },
                    onClickPlay = { _, _ -> },
                    letterPosition = { letter ->
                        cards.indexOfFirst { it.name.uppercase() >= letter.toString() }.let { if (it < 0) cards.size else it }
                    },
                    gridFocusRequester = gridFocusRequester,
                    showJumpButtons = false,
                    showLetterButtons = true,
                    modifier = Modifier.fillMaxSize(),
                    initialPosition = 0,
                    positionCallback = { _, _ -> },
                    columns = columns,
                    spacing = spacing,
                    cardContent = { (item, _, onClick, onLongClick, _, mod) ->
                        GenreCard(genre = item, onClick = onClick, onLongClick = onLongClick, modifier = mod)
                    },
                )
            }
        }
    }
}
