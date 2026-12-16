package com.github.damontecres.wholphin.ui.detail.collection

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.services.AwardsService
import com.github.damontecres.wholphin.services.NominatedCategory
import com.github.damontecres.wholphin.ui.launchIO
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

/** Winners of an award category collection, as given by the server's awards plugin */
data class CollectionWinners(
    val ids: Set<String> = emptySet(),
    val text: String = "",
    /** In an award edition collection: each title's categories (won first) */
    val categories: Map<String, List<NominatedCategory>> = emptyMap(),
    /** The edition's categories, in the award's own order */
    val categoryOrder: List<String> = emptyList(),
) {
    val isEdition get() = categories.isNotEmpty()

    /** The same, with the winner band only on who won [category] */
    fun onlyIn(category: String): CollectionWinners =
        copy(ids = categories.filterValues { list -> list.any { it.category == category && it.won } }.keys.intersect(ids))

    /** Ids (any format) of the titles nominated in [category] */
    fun idsIn(category: String): List<java.util.UUID> =
        categories
            .filterValues { list -> list.any { it.category == category } }
            .keys
            .mapNotNull { k -> runCatching { java.util.UUID.fromString(k.replaceFirst(Regex("(\\w{8})(\\w{4})(\\w{4})(\\w{4})(\\w{12})"), "$1-$2-$3-$4-$5")) }.getOrNull() }

    private fun key(id: UUID?) = id?.toString()?.replace("-", "")

    fun isWinner(id: UUID?) = key(id) in ids

    fun categoriesOf(id: UUID?): List<NominatedCategory> = categories[key(id)].orEmpty()
}

@HiltViewModel(assistedFactory = CollectionWinnersViewModel.Factory::class)
class CollectionWinnersViewModel
    @AssistedInject
    constructor(
        private val awardsService: AwardsService,
        @Assisted private val collectionId: UUID,
    ) : ViewModel() {
        @AssistedFactory
        interface Factory {
            fun create(collectionId: UUID): CollectionWinnersViewModel
        }

        private val _winners = MutableStateFlow(CollectionWinners())
        val winners: StateFlow<CollectionWinners> = _winners

        init {
            viewModelScope.launchIO {
                val config = awardsService.config() ?: return@launchIO
                // Edition collection ("Óscar 2025"): categories of each title, winners = won anything
                val nominations = awardsService.collectionNominations(collectionId)
                val categories =
                    nominations
                        ?.items
                        ?.associate { it.itemId.replace("-", "").lowercase() to it.categories.sortedByDescending { c -> c.won } }
                        .orEmpty()
                val winners =
                    if (nominations != null) {
                        categories.filterValues { list -> list.any { it.won } }.keys
                    } else {
                        // Category collection: the plugin's winners list
                        awardsService.collectionWinners(collectionId).map { it.lowercase() }.toSet()
                    }
                if (winners.isNotEmpty() || categories.isNotEmpty()) {
                    _winners.value =
                        CollectionWinners(
                            ids = if (config.showWinnerBand) winners else emptySet(),
                            text = config.winnerBandText,
                            categories = categories,
                            categoryOrder = nominations?.categories.orEmpty(),
                        )
                }
            }
        }
    }

/**
 * The winners of the collection if it is an award category (e.g. "Best Picture" of an edition),
 * so their posters can carry the winner band. Empty for any other collection.
 */
@Composable
fun rememberCollectionWinners(collectionId: UUID): CollectionWinners {
    val viewModel: CollectionWinnersViewModel =
        hiltViewModel<CollectionWinnersViewModel, CollectionWinnersViewModel.Factory>(
            key = "winners_$collectionId",
            creationCallback = { it.create(collectionId) },
        )
    val winners by viewModel.winners.collectAsState()
    return winners
}

/**
 * A diagonal band across the top-left corner of a poster, e.g. "GANADORA". Meant for [GridCard]'s
 * overlay, so it is part of the poster and grows with it. Every size comes from the poster's width
 * and the text is made to fit between the two edges: the whole word is always readable.
 */
@Composable
fun BoxScope.WinnerBand(
    text: String,
    modifier: Modifier = Modifier,
) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    androidx.compose.foundation.layout.Spacer(
        modifier =
            modifier
                .matchParentSize()
                .clipToBounds()
                .drawWithCache {
                    // The band's middle line goes from the left edge (0, side) to the top edge (side, 0)
                    val side = size.width * 0.74f
                    val thick = size.width * 0.16f
                    // Where the word fits: the band's length less the corners the poster's edges cut off
                    val room = side * 1.4142f - thick * 1.5f

                    fun measure(px: Float) =
                        measurer.measure(
                            text,
                            androidx.compose.ui.text.TextStyle(
                                color = Color(0xFF1A1A1A),
                                fontWeight = FontWeight.Bold,
                                fontSize = px.toSp(),
                                letterSpacing = (px * 0.05f).toSp(),
                            ),
                            maxLines = 1,
                            softWrap = false,
                        )
                    var px = thick * 0.68f
                    var word = measure(px)
                    if (word.size.width > room) {
                        px *= room / word.size.width
                        word = measure(px)
                    }
                    val middle = androidx.compose.ui.geometry.Offset(side / 2, side / 2)
                    onDrawBehind {
                        rotate(-45f, middle) {
                            drawRect(
                                Color(0xFFD4AF37),
                                topLeft = androidx.compose.ui.geometry.Offset(middle.x - side, middle.y - thick / 2),
                                size = androidx.compose.ui.geometry.Size(side * 2, thick),
                            )
                            drawText(
                                word,
                                topLeft =
                                    androidx.compose.ui.geometry.Offset(
                                        middle.x - word.size.width / 2f,
                                        middle.y - word.size.height / 2f,
                                    ),
                            )
                        }
                    }
                },
    )
}

/** Under a poster in an award edition collection: its categories, won ones in gold with a star */
@Composable
fun NominationsText(
    categories: List<NominatedCategory>,
    modifier: Modifier = Modifier,
) {
    if (categories.isEmpty()) return
    Text(
        text =
            androidx.compose.ui.text.buildAnnotatedString {
                categories.forEachIndexed { i, c ->
                    if (i > 0) append(" · ")
                    if (c.won) {
                        withStyle(androidx.compose.ui.text.SpanStyle(color = Color(0xFFD4AF37), fontWeight = FontWeight.Bold)) {
                            append("★ " + c.category)
                            if (c.performers.isNotEmpty()) append(" (" + c.performers.joinToString(", ") + ")")
                        }
                    } else {
                        withStyle(androidx.compose.ui.text.SpanStyle(color = Color(0xFF9E9E9E))) {
                            append(c.category)
                            if (c.performers.isNotEmpty()) append(" (" + c.performers.joinToString(", ") + ")")
                        }
                    }
                }
            },
        fontSize = 10.sp,
        lineHeight = 12.sp,
        maxLines = 3,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        modifier = modifier.padding(top = 2.dp, start = 2.dp, end = 2.dp),
    )
}


/**
 * Wholphin+: in an award edition collection ("Óscar 2025"), a bar with its categories; choosing one
 * shows only the titles nominated in it ("Todas" shows them all again).
 */
@OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)
@androidx.compose.runtime.Composable
fun AwardCategoryBar(
    winners: CollectionWinners,
    selectedIds: Collection<java.util.UUID>?,
    onSelect: (List<java.util.UUID>?) -> Unit,
    modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
    onSelectName: (String?) -> Unit = {},
) {
    val selected = selectedIds?.toSet()
    androidx.compose.foundation.lazy.LazyRow(
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        modifier = modifier,
    ) {
        item {
            androidx.tv.material3.FilterChip(selected = selected == null, onClick = {
                onSelect(null)
                onSelectName(null)
            }) {
                androidx.tv.material3.Text("Todas")
            }
        }
        items(winners.categoryOrder.size) { i ->
            val cat = winners.categoryOrder[i]
            val ids = winners.idsIn(cat)
            if (ids.isNotEmpty()) {
                androidx.tv.material3.FilterChip(
                    selected = selected != null && selected == ids.toSet(),
                    onClick = {
                        onSelect(ids)
                        onSelectName(cat)
                    },
                ) { androidx.tv.material3.Text(cat) }
            }
        }
    }
}
