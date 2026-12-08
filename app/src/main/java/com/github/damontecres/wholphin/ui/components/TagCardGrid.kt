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
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.data.model.CollectionFolderFilter
import com.github.damontecres.wholphin.data.model.GetItemsFilter
import com.github.damontecres.wholphin.services.ImageUrlService
import com.github.damontecres.wholphin.services.NavigationManager
import com.github.damontecres.wholphin.ui.OneTimeLaunchedEffect
import com.github.damontecres.wholphin.ui.cards.GenreCard
import com.github.damontecres.wholphin.ui.detail.CardGrid
import com.github.damontecres.wholphin.ui.launchIO
import com.github.damontecres.wholphin.ui.nav.Destination
import com.github.damontecres.wholphin.ui.tryRequestFocus
import com.github.damontecres.wholphin.util.DataLoadingState
import com.github.damontecres.wholphin.util.GetItemsRequestHandler
import com.github.damontecres.wholphin.util.WholphinDispatchers
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.filterApi
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.CollectionType
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import timber.log.Timber
import java.util.UUID

/**
 * Tags used as themes are the plain ones: tags with a prefix like "source:value" are technical
 * (written by scripts or plugins) and are not shown.
 */
fun isThemeTag(tag: String): Boolean = tag.isNotBlank() && ':' !in tag

@HiltViewModel(assistedFactory = TagViewModel.Factory::class)
class TagViewModel
    @AssistedInject
    constructor(
        private val api: ApiClient,
        private val imageUrlService: ImageUrlService,
        private val serverRepository: ServerRepository,
        val navigationManager: NavigationManager,
        @Assisted private val itemId: UUID,
        @Assisted private val includeItemTypes: List<BaseItemKind>?,
    ) : ViewModel() {
        @AssistedFactory
        interface Factory {
            fun create(
                itemId: UUID,
                includeItemTypes: List<BaseItemKind>?,
            ): TagViewModel
        }

        private val _state = MutableStateFlow(TagGridState())
        val state: StateFlow<TagGridState> = _state

        fun init(cardWidthPx: Int) {
            _state.update { it.copy(item = DataLoadingState.Loading) }
            viewModelScope.launchIO {
                try {
                    val item = api.libraryApi.getItem(itemId = itemId).content.let { BaseItem(it, false) }
                    val userId = serverRepository.currentUser?.id
                    val tags =
                        api.filterApi
                            .getQueryFiltersLegacy(
                                userId = userId,
                                parentId = itemId,
                                includeItemTypes = includeItemTypes,
                            ).content.tags
                            .orEmpty()
                            .filter(::isThemeTag)
                            .distinct()
                            .sortedBy { it.lowercase() }
                            .map { Genre(id = tagId(it), name = it, imageUrl = null) }
                    _state.update { it.copy(item = DataLoadingState.Success(item), tags = tags) }

                    // One backdrop per theme, from a random title that has it
                    val semaphore = Semaphore(4)
                    val withImages =
                        tags
                            .map { tag ->
                                async(WholphinDispatchers.IO) {
                                    semaphore.withPermit {
                                        val x =
                                            GetItemsRequestHandler
                                                .execute(
                                                    api,
                                                    GetItemsRequest(
                                                        userId = userId,
                                                        parentId = itemId,
                                                        recursive = true,
                                                        limit = 1,
                                                        sortBy = listOf(ItemSortBy.RANDOM),
                                                        imageTypes = listOf(ImageType.BACKDROP),
                                                        imageTypeLimit = 1,
                                                        includeItemTypes = includeItemTypes,
                                                        tags = listOf(tag.name),
                                                        enableTotalRecordCount = false,
                                                    ),
                                                ).content.items
                                                .firstOrNull()
                                        tag.copy(
                                            imageUrl =
                                                x?.let {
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
                                                },
                                        )
                                    }
                                }
                            }.awaitAll()
                    _state.update { it.copy(tags = withImages) }
                } catch (ex: Exception) {
                    Timber.e(ex, "Error fetching tags")
                    _state.update { it.copy(item = DataLoadingState.Error(ex)) }
                }
            }
        }

        fun positionOfLetter(letter: Char): Int =
            _state.value.tags
                .indexOfFirst { it.name.uppercase() >= letter.toString() }
                .let { if (it < 0) _state.value.tags.size else it }
    }

data class TagGridState(
    val item: DataLoadingState<BaseItem> = DataLoadingState.Pending,
    val tags: List<Genre> = emptyList(),
)

private fun tagId(tag: String): UUID = UUID.nameUUIDFromBytes(tag.toByteArray())

/**
 * A grid of the themes (plain tags) used in a library, like the genres grid. Choosing one shows
 * the library's titles with that tag.
 */
@Composable
fun TagCardGrid(
    itemId: UUID,
    includeItemTypes: List<BaseItemKind>?,
    collectionType: CollectionType,
    modifier: Modifier = Modifier,
    viewModel: TagViewModel =
        hiltViewModel<TagViewModel, TagViewModel.Factory>(
            creationCallback = { it.create(itemId, includeItemTypes) },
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
    when (val st = state.item) {
        DataLoadingState.Pending,
        DataLoadingState.Loading,
        -> LoadingPage(modifier.focusable())

        is DataLoadingState.Error -> ErrorMessage(st, modifier.focusable())

        is DataLoadingState.Success<BaseItem> -> {
            Box(modifier = modifier) {
                LaunchedEffect(Unit) { gridFocusRequester.tryRequestFocus() }
                val parent = st.data
                CardGrid(
                    pager = state.tags,
                    onClickItem = { _, tag ->
                        viewModel.navigationManager.navigateTo(
                            Destination.FilteredCollection(
                                itemId = itemId,
                                // Browsed like a genre: same screen and filter options
                                parentType = BaseItemKind.GENRE,
                                filter =
                                    CollectionFolderFilter(
                                        nameOverride = listOfNotNull(tag.name, parent.title).joinToString(" "),
                                        filter = GetItemsFilter(tags = listOf(tag.name), includeItemTypes = includeItemTypes),
                                        useSavedLibraryDisplayInfo = true,
                                        libraryDisplayInfoIdOverride = "${itemId}_tags",
                                    ),
                                recursive = true,
                                collectionType = collectionType,
                            ),
                        )
                    },
                    onLongClickItem = { _, _ -> },
                    onClickPlay = { _, _ -> },
                    letterPosition = { viewModel.positionOfLetter(it) },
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
