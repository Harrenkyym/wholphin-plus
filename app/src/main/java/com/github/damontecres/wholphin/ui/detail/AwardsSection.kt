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
import com.github.damontecres.wholphin.services.Award
import com.github.damontecres.wholphin.services.AwardsService
import com.github.damontecres.wholphin.services.NavigationManager
import com.github.damontecres.wholphin.ui.launchIO
import com.github.damontecres.wholphin.ui.nav.Destination
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import java.util.UUID

/** Main awards first, like FilmAffinity; the rest keep the server's order */
private val AWARD_ORDER =
    listOf(
        "Óscar", "Globos de Oro", "BAFTA", "César", "Goya", "Premios del Cine Europeo",
        "Festival de Cannes", "Festival de Venecia", "Berlinale", "Festival de San Sebastián",
    )
private const val VISIBLE_LINES = 6
private val Gold = Color(0xFFD4AF37)

/** One line of the block: one award and edition, e.g. "1961  Óscar: 5 premios: … 10 nominaciones" */
data class AwardLine(
    val name: String,
    val edition: String,
    val won: List<Award>,
    val nominated: List<Award>,
    val linkId: UUID?,
    val linkIsCollection: Boolean,
    val isList: Boolean = false,
) {
    val total get() = won.size + nominated.size
}

data class AwardsBlock(
    val title: String,
    val wins: Int,
    val nominations: Int,
    val lines: List<AwardLine>,
)

fun groupAwards(awards: List<Award>): List<AwardLine> {
    val groups = LinkedHashMap<Pair<String, String>, MutableList<Award>>()
    awards.forEach { groups.getOrPut(it.name to it.edition) { mutableListOf() }.add(it) }
    return groups.entries
        .mapIndexed { pos, (key, list) ->
            val won = list.filter { it.won }
            // One won category with its own collection: the line goes there; otherwise to the edition
            val collection = won.singleOrNull()?.collectionId?.toUUIDOrNull()
            val edition = list.firstNotNullOfOrNull { it.editionId ?: it.awardId }?.toUUIDOrNull()
            Triple(
                pos,
                key,
                AwardLine(
                    key.first,
                    key.second,
                    won,
                    list.filter { !it.won },
                    collection ?: edition,
                    collection != null || list.any { it.editionIsCollection },
                    list.all { it.isList },
                ),
            )
        }.sortedWith(
            compareBy<Triple<Int, Pair<String, String>, AwardLine>>(
                { AWARD_ORDER.indexOf(it.second.first).let { i -> if (i < 0) AWARD_ORDER.size else i } },
                { if (AWARD_ORDER.contains(it.second.first)) it.second.second else "" },
                { it.first },
            ),
        ).map { it.third }
}

private fun plural(
    n: Int,
    one: String,
    many: String,
) = "$n " + if (n == 1) one else many

@HiltViewModel(assistedFactory = AwardsViewModel.Factory::class)
class AwardsViewModel
    @AssistedInject
    constructor(
        private val awardsService: AwardsService,
        val navigationManager: NavigationManager,
        @Assisted private val itemId: UUID,
    ) : ViewModel() {
        @AssistedFactory
        interface Factory {
            fun create(itemId: UUID): AwardsViewModel
        }

        private val _block = MutableStateFlow<AwardsBlock?>(null)
        val block: StateFlow<AwardsBlock?> = _block

        init {
            viewModelScope.launchIO {
                val config = awardsService.config() ?: return@launchIO
                if (!config.showOnDetails) return@launchIO
                val awards = awardsService.itemAwards(itemId)?.awards.orEmpty()
                if (awards.isEmpty()) return@launchIO
                _block.value =
                    AwardsBlock(
                        title = config.title,
                        wins = awards.count { it.won && !it.isList },
                        nominations = awards.count { !it.isList },
                        lines = groupAwards(awards),
                    )
            }
        }

        /** Opens the awards view at that award and edition (no collections), like the web */
        fun open(line: AwardLine) {
            if (line.edition.isNotBlank()) {
                navigationManager.navigateTo(Destination.Awards(award = line.name, edition = line.edition))
                return
            }
            val id = line.linkId ?: return
            navigationManager.navigateTo(
                Destination.MediaItem(id, if (line.linkIsCollection) BaseItemKind.BOX_SET else BaseItemKind.FOLDER),
            )
        }
    }

/**
 * The item's awards and nominations as their own block on the details page (after the cast):
 * one line per award and edition, wins by name and nominations as a number, like FilmAffinity.
 * Shows nothing if the server has no awards plugin or the item has no awards.
 */
@Composable
fun AwardsSection(
    itemId: UUID,
    modifier: Modifier = Modifier,
    viewModel: AwardsViewModel =
        hiltViewModel<AwardsViewModel, AwardsViewModel.Factory>(
            key = "awards_$itemId",
            creationCallback = { it.create(itemId) },
        ),
) {
    val block by viewModel.block.collectAsState()
    val b = block ?: return
    var showAll by remember(itemId) { mutableStateOf(false) }
    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier.padding(horizontal = 16.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(b.title, style = MaterialTheme.typography.titleLarge)
            Text(
                plural(b.wins, "premio", "premios") + " · " + plural(b.nominations, "nominación", "nominaciones"),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        val lines = if (showAll) b.lines else b.lines.take(VISIBLE_LINES)
        lines.forEach { line -> AwardLineRow(line, onClick = { viewModel.open(line) }) }
        if (!showAll && b.lines.size > VISIBLE_LINES) {
            // Same discreet focus as the lines, and as wide, so going down reaches it
            Surface(
                onClick = { showAll = true },
                shape = ClickableSurfaceDefaults.shape(MaterialTheme.shapes.small),
                colors =
                    ClickableSurfaceDefaults.colors(
                        containerColor = Color.Transparent,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        focusedContainerColor = Color.White.copy(alpha = 0.12f),
                        focusedContentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                border =
                    ClickableSurfaceDefaults.border(
                        focusedBorder =
                            androidx.tv.material3.Border(
                                androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.5f)),
                            ),
                    ),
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

@Composable
private fun AwardLineRow(
    line: AwardLine,
    onClick: () -> Unit,
) {
    val text =
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = if (line.won.isNotEmpty()) Gold else Color.Unspecified)) {
                append(line.name)
            }
            when {
                // A list (AFI, NBR...): just where it is, no "nominated"
                line.isList -> append(": " + (line.won + line.nominated).joinToString(", ") { it.label })

                line.won.isNotEmpty() -> {
                    append(if (line.won.size > 1) ": " + plural(line.won.size, "premio", "premios") + ": " else ": ")
                    append(line.won.joinToString(", ") { it.label })
                    if (line.total > line.won.size) append(". " + plural(line.total, "nominación", "nominaciones"))
                }

                line.total == 1 -> append(": nominada a " + line.nominated.first().label)

                else -> append(": " + plural(line.total, "nominación", "nominaciones"))
            }
        }
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(MaterialTheme.shapes.small),
        // A discreet focus: a soft highlight, no zoom (the year stays visible)
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onSurface,
                focusedContainerColor = Color.White.copy(alpha = 0.12f),
                focusedContentColor = MaterialTheme.colorScheme.onSurface,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border =
            ClickableSurfaceDefaults.border(
                focusedBorder =
                    androidx.tv.material3.Border(
                        androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.5f)),
                    ),
            ),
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
