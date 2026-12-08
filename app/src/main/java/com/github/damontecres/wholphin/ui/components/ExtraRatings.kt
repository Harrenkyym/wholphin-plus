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
import com.github.damontecres.wholphin.services.ServerPluginApi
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
        private val serverPluginApi: ServerPluginApi,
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
                _ratings.value = runCatching { serverPluginApi.fetchExtraRatings(itemId) }.getOrDefault(emptyList())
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
    quickDetails: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ExtraRatingsViewModel =
        hiltViewModel<ExtraRatingsViewModel, ExtraRatingsViewModel.Factory>(
            key = "ratings_$itemId",
            creationCallback = { it.create(itemId) },
        ),
) {
    val ratings by viewModel.ratings.collectAsState()
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        quickDetails()
        ratings.forEach { r ->
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = Color(0xFFF5C518), fontWeight = FontWeight.Bold)) { append(r.short) }
                    append(" ")
                    append("%.1f".format(r.value))
                },
                style = MaterialTheme.typography.titleSmall,
            )
        }
    }
}
