package com.github.damontecres.wholphin.ui.detail.collection

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.Card
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.FilterChip
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.preferences.UserPreferences
import com.github.damontecres.wholphin.services.AwardEditionView
import com.github.damontecres.wholphin.services.AwardEditionsView
import com.github.damontecres.wholphin.services.AwardsService
import com.github.damontecres.wholphin.services.AwardsView
import com.github.damontecres.wholphin.services.NavigationManager
import com.github.damontecres.wholphin.services.Nominee
import com.github.damontecres.wholphin.ui.SlimItemFields
import com.github.damontecres.wholphin.ui.cards.GridCard
import com.github.damontecres.wholphin.ui.components.QuickDetails
import com.github.damontecres.wholphin.ui.detail.CardGrid
import com.github.damontecres.wholphin.ui.detail.CardGridItem
import com.github.damontecres.wholphin.ui.launchIO
import com.github.damontecres.wholphin.ui.nav.Destination
import com.github.damontecres.wholphin.ui.tryRequestFocus
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import timber.log.Timber
import java.util.UUID

/**
 * Wholphin+: awards without collections. The server's awards plugin answers `/Premios/Vista`:
 * the list of awards, the editions of one, and one edition with its titles (most wins first),
 * their categories and who won. Same page as on the web: Premio -> Año -> Todas · Ganadoras ·
 * one category, with the WINNER band and each title's categories under its poster.
 */
data class AwardsState(
    val loading: Boolean = true,
    val failed: Boolean = false,
    val awards: AwardsView? = null,
    val editions: AwardEditionsView? = null,
    val edition: AwardEditionView? = null,
    val items: List<BaseItem> = emptyList(),
    val winners: CollectionWinners = CollectionWinners(),
    /** Category -> who was nominated */
    val nominees: Map<String, List<Nominee>> = emptyMap(),
)

/** A poster of the edition; in one category, one per [nominee] (a film with three nominees is there three times) */
private data class AwardCard(
    val item: BaseItem,
    val nominee: Nominee? = null,
) : CardGridItem {
    override val gridId get() = item.gridId + (nominee?.name.orEmpty())
    override val playable get() = item.playable
    override val sortName get() = item.sortName
}

@HiltViewModel(assistedFactory = AwardsViewModel.Factory::class)
class AwardsViewModel
    @AssistedInject
    constructor(
        private val awardsService: AwardsService,
        private val api: ApiClient,
        val navigationManager: NavigationManager,
        private val backdropService: com.github.damontecres.wholphin.services.BackdropService,
        @Assisted("award") private val award: String?,
        @Assisted("edition") private val edition: String?,
    ) : ViewModel() {
        @AssistedFactory
        interface Factory {
            fun create(
                @Assisted("award") award: String?,
                @Assisted("edition") edition: String?,
            ): AwardsViewModel
        }

        private val _state = MutableStateFlow(AwardsState())
        val state: StateFlow<AwardsState> = _state

        init {
            viewModelScope.launchIO {
                try {
                    when {
                        award == null -> {
                            val list = awardsService.viewAwards()
                            _state.update { it.copy(loading = false, failed = list == null, awards = list) }
                        }

                        edition == null -> {
                            val eds = awardsService.viewEditions(award)
                            _state.update { it.copy(loading = false, failed = eds == null, editions = eds) }
                        }

                        else -> {
                            val view = awardsService.viewEdition(award, edition)
                            if (view == null) {
                                _state.update { it.copy(loading = false, failed = true) }
                                return@launchIO
                            }
                            val config = awardsService.config()
                            val categories =
                                view.items.associate {
                                    it.itemId.replace("-", "").lowercase() to it.categories.sortedByDescending { c -> c.won }
                                }
                            val winnerIds = categories.filterValues { list -> list.any { it.won } }.keys
                            val items = loadItems(view.items.map { it.itemId })
                            val nominees = awardsService.nominees(award, edition)
                            _state.update {
                                it.copy(
                                    loading = false,
                                    edition = view,
                                    items = items,
                                    nominees = nominees,
                                    winners =
                                        CollectionWinners(
                                            ids = if (config?.showWinnerBand != false) winnerIds else emptySet(),
                                            text = config?.winnerBandText ?: "GANADORA",
                                            categories = categories,
                                            categoryOrder = view.categories,
                                        ),
                                )
                            }
                        }
                    }
                } catch (ex: Exception) {
                    Timber.w(ex, "Awards view")
                    _state.update { it.copy(loading = false, failed = true) }
                }
            }
        }

        private fun toUuid(id: String): UUID? =
            runCatching {
                UUID.fromString(id.replace("-", "").replaceFirst(Regex("(\\w{8})(\\w{4})(\\w{4})(\\w{4})(\\w{12})"), "$1-$2-$3-$4-$5"))
            }.getOrNull()

        /** The titles, in the plugin's order (most wins first) */
        private suspend fun loadItems(ids: List<String>): List<BaseItem> {
            val uuids = ids.mapNotNull { toUuid(it) }
            val byId = HashMap<UUID, BaseItem>()
            uuids.chunked(100).forEach { chunk ->
                api.libraryApi
                    .getItems(GetItemsRequest(ids = chunk, fields = SlimItemFields))
                    .content.items
                    .forEach { byId[it.id] = BaseItem(it, false) }
            }
            return uuids.mapNotNull { byId[it] }
        }

        fun open(destination: Destination) = navigationManager.navigateTo(destination)

        /** The focused title's backdrop behind the page, as on the home page */
        fun focus(item: BaseItem) {
            viewModelScope.launchIO { backdropService.submit(item) }
        }
    }

@Composable
fun AwardsPage(
    preferences: UserPreferences,
    destination: Destination.Awards,
    modifier: Modifier = Modifier,
    viewModel: AwardsViewModel =
        hiltViewModel<AwardsViewModel, AwardsViewModel.Factory>(
            key = "awards_${destination.award}_${destination.edition}",
            creationCallback = { it.create(destination.award, destination.edition) },
        ),
) {
    val state by viewModel.state.collectAsState()
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, top = 16.dp),
    ) {
        when {
            state.loading -> {
                Text("Preparando los premios…", style = MaterialTheme.typography.titleMedium)
            }

            state.failed -> {
                Text("No se han podido cargar los premios. Prueba de nuevo en un momento.", style = MaterialTheme.typography.titleMedium)
            }

            state.awards != null -> {
                AwardsList(state.awards!!) { viewModel.open(Destination.Awards(award = it)) }
            }

            state.editions != null -> {
                EditionsList(state.editions!!) { viewModel.open(Destination.Awards(award = destination.award, edition = it)) }
            }

            state.edition != null -> {
                EditionGrid(preferences, state, onOpen = { viewModel.open(it.destination()) }, onFocus = viewModel::focus)
            }
        }
    }
}

@Composable
private fun TitleBlock(
    title: String,
    subtitle: String,
    description: String = "",
) {
    Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
    if (subtitle.isNotBlank()) {
        Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (description.isNotBlank()) {
        Text(
            description,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(.75f),
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TextCard(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(onClick = onClick, modifier = modifier.height(88.dp)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun AwardsList(
    view: AwardsView,
    onOpen: (String) -> Unit,
) {
    val first = remember { FocusRequester() }
    TitleBlock("Premios", "${view.awards.size} premios con películas o series de la videoteca")
    LazyVerticalGrid(
        columns = GridCells.Fixed(4),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(view.awards.size) { i ->
            val a = view.awards[i]
            TextCard(
                title = a.name,
                subtitle = "${a.editions} ediciones · ${a.titles} títulos" + if (a.type == "lista") " · lista" else "",
                onClick = { onOpen(a.name) },
                modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
            )
        }
    }
    LaunchedEffect(view) { first.tryRequestFocus() }
}

@Composable
private fun EditionsList(
    view: AwardEditionsView,
    onOpen: (String) -> Unit,
) {
    val first = remember { FocusRequester() }
    TitleBlock(view.award, "${view.editions.size} ediciones", view.description)
    LazyVerticalGrid(
        columns = GridCells.Fixed(6),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(view.editions.size) { i ->
            val e = view.editions[i]
            TextCard(
                title = e.edition,
                subtitle = "${e.titles} títulos · ${e.winners} ganadoras",
                onClick = { onOpen(e.edition) },
                modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
            )
        }
    }
    LaunchedEffect(view) { first.tryRequestFocus() }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun EditionGrid(
    preferences: UserPreferences,
    state: AwardsState,
    onOpen: (BaseItem) -> Unit,
    onFocus: (BaseItem) -> Unit = {},
) {
    val view = state.edition ?: return
    val winners = state.winners
    // null = Todas; "" = Ganadoras; otherwise one category
    var chosen by remember(view) { mutableStateOf<String?>(null) }
    var focused by remember(view) { mutableStateOf<BaseItem?>(null) }
    val shownFilms =
        remember(view, chosen, state.items) {
            when (chosen) {
                null -> state.items
                "" -> state.items.filter { winners.isWinner(it.id) }
                else -> {
                    val ids = winners.idsIn(chosen!!).toSet()
                    state.items.filter { it.id in ids }
                }
            }
        }
    val shownWinners =
        remember(view, chosen, winners) {
            if (chosen.isNullOrEmpty()) winners else winners.onlyIn(chosen!!)
        }

    val shownItems =
        remember(shownFilms, chosen, state.nominees) {
            val who = chosen?.takeIf { it.isNotEmpty() }?.let { state.nominees[it] }.orEmpty()
            if (who.isEmpty()) {
                shownFilms.map { AwardCard(it) }
            } else {
                // The server's order: winners first, the nominees of a film together
                val films = shownFilms.associateBy { it.id.toString().replace("-", "") }
                val cards = who.mapNotNull { n -> films[n.id]?.let { AwardCard(it, n) } }
                cards + shownFilms.filter { f -> cards.none { it.item.id == f.id } }.map { AwardCard(it) }
            }
        }

    // Header (half the screen at most): the edition, or the focused title as on the home page
    // (backdrop, logo, country, FA, genres | themes, short overview, direction and cast)
    LaunchedEffect(focused) { focused?.let(onFocus) }
    // Fixed height, the same for every title (Jaime 11-12): never more than half the screen, the
    // logo always at the top; whatever does not fit is cut (the overview ends in "…")
    Box(Modifier.height(205.dp).fillMaxWidth().clipToBounds()) {
        val item = focused
        if (item == null) {
            Column {
                TitleBlock(
                    "${view.award} ${view.edition}",
                    "${state.items.size} títulos · ${winners.ids.size} ganadoras",
                    view.description,
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                com.github.damontecres.wholphin.ui.main.HomePageHeader(
                    item = item,
                    showLogo = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
    // Todas · Ganadoras | one category
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 4.dp),
        // Back up from the posters to the chosen category, not to whichever is above
        modifier = Modifier.focusRestorer(),
    ) {
        item {
            FilterChip(selected = chosen == null, onClick = { chosen = null }) { Text("Todas") }
        }
        item {
            FilterChip(selected = chosen == "", onClick = { chosen = "" }) { Text("Ganadoras") }
        }
        items(view.categories.size) { i ->
            val cat = view.categories[i]
            if (winners.idsIn(cat).isNotEmpty()) {
                FilterChip(selected = chosen == cat, onClick = { chosen = cat }) {
                    Text(cat.removePrefix("Mejor ").replaceFirstChar { it.uppercase() })
                }
            }
        }
    }
    val gridFocus = remember { FocusRequester() }
    CardGrid(
        pager = shownItems,
        onClickItem = { _, card -> onOpen(card.item) },
        onLongClickItem = { _, _ -> },
        onClickPlay = { _, card -> onOpen(card.item) },
        letterPosition = { 0 },
        gridFocusRequester = gridFocus,
        showJumpButtons = false,
        showLetterButtons = false,
        modifier = Modifier.fillMaxSize(),
        positionCallback = { _, position -> focused = shownItems.getOrNull(position)?.item },
        cardContent = { (card, _, onClick, onLongClick, widthPx, mod) ->
            val item = card?.item
            val nominee = card?.nominee
            val interaction = remember { MutableInteractionSource() }
            val isFocused by interaction.collectIsFocusedAsState()
            // The title leaves 12 dp under it until the poster grows: this text goes right below it
            val up by animateDpAsState(if (isFocused) 0.dp else (-8).dp, label = "up")
            Column {
                Box {
                    GridCard(
                        item = item,
                        onClick = onClick,
                        onLongClick = onLongClick,
                        showTitle = true,
                        fillWidth = widthPx,
                        modifier = mod,
                        interactionSource = interaction,
                        overlay = {
                            // With several nominees of the same film, only on who won
                            if (shownWinners.isWinner(item?.id) && nominee?.won != false) WinnerBand(shownWinners.text)
                        },
                    )
                }
                // In its own layer: text and clip of the scrolling box move together
                Box(Modifier.graphicsLayer { translationY = up.toPx() }) {
                    if (chosen.isNullOrEmpty() || nominee == null) {
                        // In one category without names, its film says it all
                        if (chosen.isNullOrEmpty()) NominationsText(winners.categoriesOf(item?.id))
                    } else {
                        NomineeText(nominee, widthPx, isFocused)
                    }
                }
            }
        },
        columns = 8,
        spacing = 16.dp,
    )
    LaunchedEffect(state.items) { if (state.items.isNotEmpty()) gridFocus.tryRequestFocus() }
}

/**
 * Who was nominated (together, when they share the nomination), or the song and who sings it: four
 * lines, a little wider than the poster. If it is longer, it scrolls by itself while [focused].
 */
@Composable
private fun NomineeText(
    nominee: Nominee,
    posterWidthPx: Int,
    focused: Boolean,
) {
    if (nominee.name.isBlank()) return
    val extraColor = MaterialTheme.colorScheme.onSurfaceVariant
    val text =
        remember(nominee, extraColor) {
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, fontSize = 11.sp)) { append(nominee.name) }
                if (nominee.extra.isNotBlank()) {
                    append("\n")
                    withStyle(SpanStyle(color = extraColor, fontSize = 10.sp)) { append(nominee.extra) }
                }
            }
        }
    val scroll = rememberScrollState()
    LaunchedEffect(focused, nominee) {
        if (!focused) {
            scroll.scrollTo(0)
            return@LaunchedEffect
        }
        while (true) {
            delay(1_500)
            val hidden = scroll.maxValue
            if (hidden in 1 until Int.MAX_VALUE) {
                scroll.animateScrollTo(hidden, tween(durationMillis = 1_000 + hidden * 25, easing = LinearEasing))
                delay(2_000)
                scroll.animateScrollTo(0, tween(600))
            }
        }
    }
    val density = LocalDensity.current
    val line = 13.sp
    Box(
        Modifier
            .fillMaxWidth()
            .wrapContentWidth(Alignment.CenterHorizontally, unbounded = true)
            .width(with(density) { posterWidthPx.toDp() } + 12.dp)
            .heightIn(max = with(density) { line.toDp() } * 4)
            .verticalScroll(scroll, enabled = false),
    ) {
        Text(
            text = text,
            lineHeight = line,
            letterSpacing = 0.sp,
            color = if (nominee.won) goldColor else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            // Always the whole text: the box shows its first four lines, cut between lines
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * The "Premios" library opens the awards view when the server has it; any other library (or a
 * server without the awards plugin) shows [content] as always.
 */
@Composable
fun AwardsLibraryOr(
    preferences: UserPreferences,
    libraryId: UUID,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val viewModel: AwardsLibraryViewModel =
        hiltViewModel<AwardsLibraryViewModel, AwardsLibraryViewModel.Factory>(
            key = "awardslib_$libraryId",
            creationCallback = { it.create(libraryId) },
        )
    val isAwards by viewModel.isAwards.collectAsState()
    when (isAwards) {
        null -> Box(modifier.fillMaxSize())
        true -> AwardsPage(preferences, Destination.Awards(), modifier)
        false -> content()
    }
}

@HiltViewModel(assistedFactory = AwardsLibraryViewModel.Factory::class)
class AwardsLibraryViewModel
    @AssistedInject
    constructor(
        private val api: ApiClient,
        private val awardsService: AwardsService,
        @Assisted private val libraryId: UUID,
    ) : ViewModel() {
        @AssistedFactory
        interface Factory {
            fun create(libraryId: UUID): AwardsLibraryViewModel
        }

        private val _isAwards = MutableStateFlow<Boolean?>(null)
        val isAwards: StateFlow<Boolean?> = _isAwards

        init {
            viewModelScope.launchIO {
                _isAwards.value =
                    try {
                        val name = api.libraryApi.getItem(itemId = libraryId).content.name
                        name.equals("Premios", ignoreCase = true) && awardsService.viewAwards() != null
                    } catch (ex: Exception) {
                        Timber.w(ex, "Awards library check")
                        false
                    }
            }
        }
    }

private val goldColor = Color(0xFFD4AF37)
