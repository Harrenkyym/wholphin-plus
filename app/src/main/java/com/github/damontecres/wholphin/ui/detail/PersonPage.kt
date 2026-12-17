package com.github.damontecres.wholphin.ui.detail

import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.tv.material3.surfaceColorAtElevation
import coil3.compose.AsyncImage
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.data.model.DiscoverItem
import com.github.damontecres.wholphin.preferences.UserPreferences
import com.github.damontecres.wholphin.services.FavoriteWatchManager
import com.github.damontecres.wholphin.services.NavigationManager
import com.github.damontecres.wholphin.services.SeerrService
import com.github.damontecres.wholphin.ui.AspectRatios
import com.github.damontecres.wholphin.ui.Cards
import com.github.damontecres.wholphin.ui.ItemRowFields
import com.github.damontecres.wholphin.ui.LocalImageUrlService
import com.github.damontecres.wholphin.ui.PreviewTvSpec
import com.github.damontecres.wholphin.ui.cards.SeasonCard
import com.github.damontecres.wholphin.ui.components.ErrorMessage
import com.github.damontecres.wholphin.ui.components.ExpandableFaButton
import com.github.damontecres.wholphin.ui.components.LoadingPage
import com.github.damontecres.wholphin.ui.components.LoadingRow
import com.github.damontecres.wholphin.ui.components.OverviewText
import com.github.damontecres.wholphin.ui.data.ItemDetailsDialog
import com.github.damontecres.wholphin.ui.data.ItemDetailsDialogInfo
import com.github.damontecres.wholphin.ui.data.RowColumn
import com.github.damontecres.wholphin.ui.discover.DiscoverRow
import com.github.damontecres.wholphin.ui.discover.DiscoverRowData
import com.github.damontecres.wholphin.ui.formatDate
import com.github.damontecres.wholphin.ui.ifElse
import com.github.damontecres.wholphin.ui.isNotNullOrBlank
import com.github.damontecres.wholphin.ui.launchIO
import com.github.damontecres.wholphin.ui.nav.Destination
import com.github.damontecres.wholphin.ui.rememberPosition
import com.github.damontecres.wholphin.ui.theme.WholphinTheme
import com.github.damontecres.wholphin.ui.tryRequestFocus
import com.github.damontecres.wholphin.ui.util.ResStringProvider
import com.github.damontecres.wholphin.util.ApiRequestPager
import com.github.damontecres.wholphin.util.DataLoadingState
import com.github.damontecres.wholphin.util.DiscoverRequestType
import com.github.damontecres.wholphin.util.GetItemsRequestHandler
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import timber.log.Timber
import java.time.LocalDate
import java.util.UUID

@HiltViewModel(assistedFactory = PersonViewModel.Factory::class)
class PersonViewModel
    @AssistedInject
    constructor(
        private val api: ApiClient,
        val navigationManager: NavigationManager,
        private val favoriteWatchManager: FavoriteWatchManager,
        private val seerrService: SeerrService,
        private val personRolesApi: com.github.damontecres.wholphin.services.PersonRolesApi,
        @Assisted val itemId: UUID,
    ) : ViewModel() {
        @AssistedFactory
        interface Factory {
            fun create(itemId: UUID): PersonViewModel
        }

        private val _state = MutableStateFlow(PersonState())
        val state: StateFlow<PersonState> = _state

        private suspend fun updatePerson(): BaseItem {
            val person =
                api.libraryApi
                    .getItem(itemId)
                    .content
                    .let { BaseItem(it) }
            _state.update {
                it.copy(
                    person = DataLoadingState.Success(person),
                )
            }
            return person
        }

        init {
            viewModelScope.launchIO {
                try {
                    val person = updatePerson()
                    val dto = person.data
                    viewModelScope.launchIO { fetchRoles(person.id, person.name) }
                    if ((dto.episodeCount ?: 0) > 0) {
                        fetchRow(person.id, BaseItemKind.EPISODE) { state, row ->
                            state.copy(episodes = row)
                        }
                    } else {
                        _state.update { it.copy(episodes = DataLoadingState.Success(emptyList())) }
                    }
                    viewModelScope.launchIO {
                        val results = seerrService.similar(person).orEmpty()
                        _state.update {
                            it.copy(
                                discovered = results,
                                discoverPerson = seerrService.discoverPerson(person),
                            )
                        }
                    }
                } catch (ex: Exception) {
                    Timber.e(ex, "Error fetching person %s", itemId)
                    _state.update { it.copy(person = DataLoadingState.Error(ex)) }
                }
            }
        }

        /**
         * The person's movies and shows split by what they did in each one (acting, directing,
         * writing, producing, music, other). A title appears under every role the person had in it.
         * Roles with more titles come first; "other" is always last.
         *
         * Asking the server for a person's titles can take many seconds on big libraries, so rows
         * appear as soon as each one is known: first the roles the companion plugin knows (fast),
         * then each role as the server answers, merged with what is already shown.
         */
        private suspend fun fetchRoles(
            personId: UUID,
            name: String?,
        ) {
            val byRole = arrayOfNulls<List<BaseItem>>(PERSON_ROLES.size)
            val fast = HashMap<String, List<BaseItem>>()

            fun publish(all: List<BaseItem>? = fast["Other"]) {
                val rows =
                    PERSON_ROLES
                        .mapIndexed { i, (title, types) ->
                            val known = types.flatMap { fast[it].orEmpty() }
                            PersonRoleRow(title, mergeTitles(byRole[i].orEmpty(), known))
                        }.filter { it.items.isNotEmpty() }
                        .sortedByDescending { it.items.size }
                val seen = rows.flatMap { r -> r.items.map { it.id } }.toSet()
                val other = all?.filter { it.id !in seen }?.distinctBy { it.id }.orEmpty()
                _state.update {
                    it.copy(roleRows = rows + listOfNotNull(other.takeIf { o -> o.isNotEmpty() }?.let { o -> PersonRoleRow(R.string.person_role_other, o) }))
                }
            }

            try {
                if (name != null) {
                    val known = personRolesApi.fetchRoles(name, personId)
                    val ids = known.roles.flatMap { it.ids }.distinct()
                    if (ids.isNotEmpty()) {
                        val items = fetchByIds(ids).associateBy { it.id }
                        if (known.complete && known.roles.any { it.label != null }) {
                            // The server's own rows: Interpretación, Sale en (documentaries),
                            // Conciertos, Dirección, Bandas sonoras, Fotografía, Vestuario...
                            _state.update { it.copy(roleRows = serverRows(known, items)) }
                            // What the server was still working out (shows where they are only in some
                            // episodes, other jobs): asked again, and shown if it changes anything
                            if (known.pending) {
                                for (attempt in 1..12) {
                                    kotlinx.coroutines.delay(3_000L)
                                    val full = personRolesApi.fetchRoles(name, personId)
                                    if (full.pending || full.roles.isEmpty()) continue
                                    val all = fetchByIds(full.roles.flatMap { it.ids }.distinct()).associateBy { it.id }
                                    val rows = serverRows(full, all)
                                    if (rows.isNotEmpty() && rows != state.value.roleRows) {
                                        _state.update { it.copy(roleRows = rows) }
                                    }
                                    break
                                }
                            }
                            return
                        }
                        known.roles.forEach { r -> fast[r.role] = r.ids.mapNotNull { items[it] } }
                        publish()
                    }
                    // The server already gave every role: no need for the slow per-role queries
                    if (known.complete) return
                }
                coroutineScope {
                    PERSON_ROLES.forEachIndexed { i, (_, types) ->
                        launch {
                            byRole[i] = fetchTitles(personId, types)
                            publish()
                        }
                    }
                }
                publish(fetchTitles(personId, null))
            } catch (ex: Exception) {
                Timber.e(ex, "Error fetching roles for $personId")
            }
        }

        private fun serverRows(
            known: com.github.damontecres.wholphin.services.PersonRoles,
            items: Map<UUID, BaseItem>,
        ): List<PersonRoleRow> {
            val rows =
                known.roles
                    .filter { it.role != "Other" }
                    .map { r ->
                        PersonRoleRow(R.string.person_role_other, r.ids.mapNotNull { items[it] }, r.label ?: r.role, r.characters)
                    }.filter { it.items.isNotEmpty() }
                    .let { list -> if (known.ordered) list else list.sortedByDescending { it.items.size } }
            val other =
                known.roles
                    .firstOrNull { it.role == "Other" }
                    ?.let { r -> PersonRoleRow(R.string.person_role_other, r.ids.mapNotNull { items[it] }) }
                    ?.takeIf { it.items.isNotEmpty() }
            return rows + listOfNotNull(other)
        }

        private suspend fun fetchByIds(ids: List<UUID>): List<BaseItem> =
            ids.chunked(100).flatMap { chunk ->
                api.libraryApi
                    .getItems(GetItemsRequest(ids = chunk, fields = ItemRowFields))
                    .content.items
                    .map { BaseItem(it) }
            }

        private suspend fun fetchTitles(
            personId: UUID,
            personTypes: List<String>?,
        ): List<BaseItem> =
            api.libraryApi
                .getItems(
                    GetItemsRequest(
                        personIds = listOf(personId),
                        personTypes = personTypes,
                        includeItemTypes = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES),
                        fields = ItemRowFields,
                        recursive = true,
                        limit = 500,
                        sortBy = listOf(ItemSortBy.PREMIERE_DATE, ItemSortBy.PRODUCTION_YEAR, ItemSortBy.SORT_NAME),
                        sortOrder = listOf(SortOrder.DESCENDING, SortOrder.DESCENDING, SortOrder.ASCENDING),
                    ),
                ).content.items
                .map { BaseItem(it) }

        private fun fetchRow(
            itemId: UUID,
            type: BaseItemKind,
            update: (PersonState, DataLoadingState<List<BaseItem?>>) -> PersonState,
        ) {
            viewModelScope.launchIO {
                _state.update {
                    update.invoke(it, DataLoadingState.Loading)
                }
                try {
                    val request =
                        GetItemsRequest(
                            personIds = listOf(itemId),
                            includeItemTypes = listOf(type),
                            fields = ItemRowFields,
                            recursive = true,
                            sortBy = listOf(ItemSortBy.PREMIERE_DATE, ItemSortBy.PRODUCTION_YEAR, ItemSortBy.SORT_NAME),
                            sortOrder = listOf(SortOrder.DESCENDING, SortOrder.DESCENDING, SortOrder.ASCENDING),
                        )
                    val pager =
                        ApiRequestPager(
                            api,
                            request,
                            GetItemsRequestHandler,
                            viewModelScope,
                            pageSize = 15,
                            useSeriesForPrimary = false,
                        ).init()
                    _state.update {
                        update.invoke(it, DataLoadingState.Success(pager))
                    }
                } catch (ex: Exception) {
                    Timber.e(ex, "Error fetching $type for $itemId")
                    _state.update {
                        update.invoke(it, DataLoadingState.Error(ex))
                    }
                }
            }
        }

        fun setFavorite(favorite: Boolean) {
            viewModelScope.launchIO {
                favoriteWatchManager.setFavorite(itemId, favorite)
                updatePerson()
            }
        }
    }

/** Jellyfin person types for each role shown on a person's page, in their default order */
private val PERSON_ROLES =
    listOf(
        R.string.person_role_acting to listOf("Actor", "GuestStar"),
        R.string.person_role_directing to listOf("Director"),
        R.string.person_role_writing to listOf("Writer"),
        R.string.person_role_producing to listOf("Producer"),
        R.string.person_role_music to listOf("Composer", "Conductor", "Lyricist", "Arranger"),
    )

/** One row of a person's page: the titles where they had a given role */
data class PersonRoleRow(
    @param:StringRes val title: Int,
    val items: List<BaseItem>,
    /** Title given by the server, used instead of [title] */
    val label: String? = null,
    /** Who they play in each title, shown under it */
    val characters: Map<UUID, String> = emptyMap(),
)

data class PersonState(
    val person: DataLoadingState<BaseItem> = DataLoadingState.Pending,
    val roleRows: List<PersonRoleRow> = emptyList(),
    val episodes: DataLoadingState<List<BaseItem?>> = DataLoadingState.Pending,
    val discovered: List<DiscoverItem> = emptyList(),
    val discoverPerson: DiscoverItem? = null,
)

@Composable
fun PersonPage(
    preferences: UserPreferences,
    destination: Destination.MediaItem,
    modifier: Modifier = Modifier,
    viewModel: PersonViewModel =
        hiltViewModel<PersonViewModel, PersonViewModel.Factory>(
            creationCallback = { it.create(destination.itemId) },
        ),
) {
    val state by viewModel.state.collectAsState()
    when (val st = state.person) {
        is DataLoadingState.Error -> {
            ErrorMessage(st, modifier)
        }

        DataLoadingState.Loading,
        DataLoadingState.Pending,
        -> {
            LoadingPage(modifier)
        }

        is DataLoadingState.Success<BaseItem> -> {
            val person = st.data
            var showOverviewDialog by remember { mutableStateOf(false) }
            val name = remember(person) { person.name ?: person.id.toString() }
            val imageUrlService = LocalImageUrlService.current
            val imageUrl =
                remember {
                    imageUrlService.getItemImageUrl(
                        itemId = person.id,
                        imageType = ImageType.PRIMARY,
                        tag = person.data.imageTags?.get(ImageType.PRIMARY),
                    )
                }
            // A long filmography is hard to navigate as a row, so it is cut at the same
            // limit as the home page rows and the rest is left to the full grid
            val maxItems = preferences.appPreferences.homePagePreferences.maxItemsPerRow
            val discovered =
                remember(state.discovered, maxItems) { state.discovered.take(maxItems) }

            PersonPageContent(
                preferences = preferences,
                name = name,
                overview = person.data.overview,
                imageUrl = imageUrl,
                birthdate = person.data.premiereDate?.toLocalDate(),
                deathdate = person.data.endDate?.toLocalDate(),
                birthPlace = person.data.productionLocations?.firstOrNull(),
                favorite = person.favorite,
                roleRows = state.roleRows,
                personId = person.id,
                episodes = state.episodes,
                onClickItem = { index, item ->
                    viewModel.navigationManager.navigateTo(item.destination())
                },
                overviewOnClick = { showOverviewDialog = true },
                favoriteOnClick = {
                    viewModel.setFavorite(!person.favorite)
                },
                discovered = discovered,
                onClickDiscover = { index, item ->
                    viewModel.navigationManager.navigateTo(item.destination)
                },
                onClickViewMoreDiscover = {
                    state.discoverPerson?.let {
                        viewModel.navigationManager.navigateTo(
                            Destination.DiscoveredItem(it, maxItems),
                        )
                    }
                },
                enableViewMoreDiscover = state.discovered.size > discovered.size,
                modifier = modifier,
            )
            AnimatedVisibility(showOverviewDialog) {
                ItemDetailsDialog(
                    info =
                        ItemDetailsDialogInfo(
                            title = name,
                            overview = person.data.overview,
                            genres = listOf(),
                            files = listOf(),
                        ),
                    showFilePath = false,
                    onDismissRequest = { showOverviewDialog = false },
                )
            }
        }
    }
}

private const val HEADER_ROW = 0

@Composable
fun PersonPageContent(
    preferences: UserPreferences,
    name: String,
    overview: String?,
    imageUrl: String?,
    birthdate: LocalDate?,
    deathdate: LocalDate?,
    birthPlace: String?,
    favorite: Boolean,
    roleRows: List<PersonRoleRow>,
    episodes: DataLoadingState<List<BaseItem?>>,
    discovered: List<DiscoverItem>,
    onClickItem: (Int, BaseItem) -> Unit,
    overviewOnClick: () -> Unit,
    favoriteOnClick: () -> Unit,
    onClickDiscover: (Int, DiscoverItem) -> Unit,
    onClickViewMoreDiscover: () -> Unit,
    enableViewMoreDiscover: Boolean,
    modifier: Modifier = Modifier,
    personId: UUID? = null,
) {
    val focusRequester = remember { FocusRequester() }
    val headerFocusRequester = remember { FocusRequester() }
    // Rows: header, one per role, episodes, discover
    val episodeRow = 1 + roleRows.size
    val discoverRow = episodeRow + 1
    var position by rememberPosition()
    LaunchedEffect(Unit) {
        if (position.row > HEADER_ROW) {
            focusRequester.tryRequestFocus()
        } else {
            headerFocusRequester.tryRequestFocus()
        }
    }
    var focusedOnHeader by remember { mutableStateOf(true) }
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        userScrollEnabled = !focusedOnHeader,
        modifier = modifier,
    ) {
        item {
            PersonHeader(
                name = name,
                overview = overview,
                imageUrl = imageUrl,
                birthdate = birthdate,
                birthPlace = birthPlace,
                deathdate = deathdate,
                favorite = favorite,
                overviewOnClick = overviewOnClick,
                favoriteOnClick = favoriteOnClick,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 480.dp)
                        .padding(top = 16.dp, bottom = 40.dp)
                        .focusRequester(headerFocusRequester)
                        .onFocusChanged {
                            focusedOnHeader = it.hasFocus
                        },
            )
        }
        // Awards and nominations (from a server plugin), before the filmography
        personId?.let { id ->
            item { PersonAwards(personId = id, modifier = Modifier.fillMaxWidth()) }
        }
        itemsIndexed(roleRows) { i, role ->
            val rowState: DataLoadingState<List<BaseItem?>> = DataLoadingState.Success(role.items)
            LoadingRow(
                title = rowTitle(role.label ?: stringResource(role.title), rowState),
                state = rowState,
                rowIndex = 1 + i,
                position = position,
                focusRequester = focusRequester,
                onClickItem = onClickItem,
                onClickPosition = { position = it },
                showIfEmpty = false,
                modifier = Modifier.fillMaxWidth(),
                cardContent = { index, item, mod, onClick, onLongClick ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.width(Cards.height2x3 * AspectRatios.TALL),
                    ) {
                        SeasonCard(
                            item = item,
                            onClick = {
                                position = RowColumn(1 + i, index)
                                onClick.invoke()
                            },
                            onLongClick = onLongClick,
                            imageHeight = Cards.height2x3,
                            modifier =
                                mod.ifElse(
                                    position.row == 1 + i && position.column == index,
                                    Modifier.focusRequester(focusRequester),
                                ),
                        )
                        role.characters[item?.id]?.let {
                            Text(
                                text = it,
                                maxLines = 2,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                            )
                        }
                    }
                },
            )
        }
        item {
            LoadingRow(
                title = rowTitle(stringResource(R.string.episodes), episodes),
                state = episodes,
                rowIndex = episodeRow,
                position = position,
                focusRequester = focusRequester,
                onClickItem = onClickItem,
                onClickPosition = { position = it },
                showIfEmpty = false,
                horizontalPadding = 24.dp,
                modifier = Modifier.fillMaxWidth(),
                cardContent = { index, item, mod, onClick, onLongClick ->
                    SeasonCard(
                        item = item,
                        onClick = {
                            position = RowColumn(episodeRow, index)
                            onClick.invoke()
                        },
                        onLongClick = onLongClick,
                        imageHeight = Cards.heightEpisode,
                        aspectRatio = item?.aspectRatio ?: AspectRatios.FOUR_THREE,
                        modifier =
                            mod
                                .ifElse(
                                    position.row == episodeRow && position.column == index,
                                    Modifier.focusRequester(focusRequester),
                                ),
                    )
                },
            )
        }
        if (discovered.isNotEmpty()) {
            item {
                DiscoverRow(
                    row =
                        DiscoverRowData(
                            ResStringProvider(R.string.discover),
                            DataLoadingState.Success(discovered),
                            DiscoverRequestType.UNKNOWN,
                        ),
                    onClickItem = { index: Int, item: DiscoverItem ->
                        position = RowColumn(discoverRow, index)
                        onClickDiscover.invoke(index, item)
                    },
                    onLongClickItem = { _, _ -> },
                    onCardFocus = {},
                    focusRequester = focusRequester,
                    enableViewMore = enableViewMoreDiscover,
                    onClickViewMore = {
                        position = RowColumn(discoverRow, discovered.size)
                        onClickViewMoreDiscover.invoke()
                    },
                )
            }
        }
    }
}

fun rowTitle(
    prefix: String,
    state: DataLoadingState<List<BaseItem?>>,
): String =
    if (state is DataLoadingState.Success) {
        "$prefix (${state.data.size})"
    } else {
        prefix
    }

@Composable
fun PersonHeader(
    name: String,
    overview: String?,
    imageUrl: String?,
    birthdate: LocalDate?,
    deathdate: LocalDate?,
    birthPlace: String?,
    favorite: Boolean,
    overviewOnClick: () -> Unit,
    favoriteOnClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(32.dp),
        modifier = modifier.bringIntoViewRequester(bringIntoViewRequester),
    ) {
        AsyncImage(
            model = imageUrl,
            contentDescription = name,
            modifier =
                Modifier
//                    .fillMaxWidth(.25f)
                    .weight(1f)
                    .clip(RoundedCornerShape(10)),
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier =
                Modifier
//                    .fillMaxWidth(.7f)
                    .weight(3f)
                    .padding(top = 16.dp, end = 32.dp)
                    .background(
                        MaterialTheme.colorScheme.surfaceColorAtElevation(1.dp),
                        RoundedCornerShape(10),
                    ).padding(16.dp),
        ) {
            Text(
                text = name,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.displaySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            birthdate?.let {
                val age = if (deathdate == null) birthdate.until(LocalDate.now())?.years else null
                val text =
                    if (age != null) {
                        stringResource(R.string.born) + ": ${formatDate(it)} (${
                            pluralStringResource(
                                R.plurals.years_old,
                                age,
                                age,
                            )
                        })"
                    } else {
                        stringResource(R.string.born) + ": ${formatDate(it)}"
                    }
                Text(
                    text = text,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (birthPlace.isNotNullOrBlank()) {
                Text(
                    text = stringResource(R.string.birthplace) + ": $birthPlace",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            deathdate?.let {
                val age = birthdate?.until(it)?.years
                val text =
                    if (age != null) {
                        stringResource(R.string.died) + ": ${formatDate(it)} (${
                            pluralStringResource(
                                R.plurals.years_old,
                                age,
                                age,
                            )
                        })"
                    } else {
                        stringResource(R.string.died) + ": ${formatDate(it)}"
                    }
                Text(
                    text = text,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val interactionSource = remember { MutableInteractionSource() }
            val buttonInteractionSource = remember { MutableInteractionSource() }
            val focused =
                interactionSource.collectIsFocusedAsState().value ||
                    buttonInteractionSource.collectIsFocusedAsState().value
            LaunchedEffect(focused) {
                if (focused) {
                    bringIntoViewRequester.bringIntoView()
                }
            }
            OverviewText(
                overview = overview ?: "",
                maxLines = 3,
                onClick = overviewOnClick,
                interactionSource = interactionSource,
                modifier = Modifier.padding(top = 8.dp),
            )
            ExpandableFaButton(
                title = if (favorite) R.string.remove_favorite else R.string.add_favorite,
                iconStringRes = R.string.fa_heart,
                onClick = favoriteOnClick,
                iconColor = if (favorite) Color.Red else Color.Unspecified,
                interactionSource = buttonInteractionSource,
                modifier = Modifier,
            )
        }
    }
}

@PreviewTvSpec
@Composable
private fun PersonPreview() {
    WholphinTheme {
        PersonHeader(
            name = "John Smith",
            overview = "John Smith is an actor",
            imageUrl = null,
            birthdate = LocalDate.of(1975, 3, 22),
            birthPlace = "Phoenix, Arizona, USA",
            deathdate = LocalDate.of(2025, 2, 1),
            overviewOnClick = {},
            favorite = true,
            favoriteOnClick = {},
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Titles from the server first (in its order), then any others already known that it did not list */
private fun mergeTitles(
    fromServer: List<BaseItem>,
    known: List<BaseItem>,
): List<BaseItem> {
    val ids = fromServer.map { it.id }.toSet()
    return fromServer + known.filter { it.id !in ids }.distinctBy { it.id }
}
