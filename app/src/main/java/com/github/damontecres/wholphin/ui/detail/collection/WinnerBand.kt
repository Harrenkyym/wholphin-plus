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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.services.AwardsService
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
) {
    fun isWinner(id: UUID?) = id != null && id.toString().replace("-", "") in ids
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
                if (!config.showWinnerBand) return@launchIO
                val ids = awardsService.collectionWinners(collectionId)
                if (ids.isNotEmpty()) _winners.value = CollectionWinners(ids.toSet(), config.winnerBandText)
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

/** A diagonal band in the top-left corner of a poster, e.g. "WINNER". Only used inside award collections. */
@Composable
fun BoxScope.WinnerBand(
    text: String,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.matchParentSize().clipToBounds()) {
        Text(
            text = text,
            color = Color(0xFF1A1A1A),
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            letterSpacing = 1.sp,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .align(Alignment.TopStart)
                    .offset(x = (-34).dp, y = 18.dp)
                    .rotate(-45f)
                    .width(130.dp)
                    .background(Color(0xFFD4AF37))
                    .padding(vertical = 3.dp),
        )
    }
}
