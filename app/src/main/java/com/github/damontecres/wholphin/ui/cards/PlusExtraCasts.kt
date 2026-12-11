package com.github.damontecres.wholphin.ui.cards

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.damontecres.wholphin.data.model.Person
import com.github.damontecres.wholphin.services.HomeSettingsService
import com.github.damontecres.wholphin.services.hilt.AuthOkHttpClient
import com.github.damontecres.wholphin.ui.launchIO
import com.github.damontecres.wholphin.util.WholphinDispatchers
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.decodeFromStream
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.imageApi
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.PersonKind
import timber.log.Timber
import java.util.UUID

/**
 * Wholphin+: other casts of a title, from the server (/wholphin/details/{id}, "repartos_extra"):
 * co-productions with two "original" casts, like Klaus in English and in Spanish. Each one is
 * shown in its own row, after the cast.
 */
@Serializable
private data class ExtraCastsDto(
    @SerialName("repartos_extra") val casts: List<ExtraCastDto> = emptyList(),
)

@Serializable
private data class ExtraCastDto(
    @SerialName("titulo") val title: String = "",
    @SerialName("personas") val people: List<ExtraCastPersonDto> = emptyList(),
)

@Serializable
private data class ExtraCastPersonDto(
    @SerialName("nombre") val name: String = "",
    @SerialName("papel") val role: String = "",
    @SerialName("id") val id: String? = null,
)

/** Id of someone in another cast who has no page in Jellyfin: shown, but opens nothing */
val NO_PAGE: UUID = UUID(0L, 0L)

private fun toUuid(id: String): UUID? =
    runCatching {
        UUID.fromString(id.replace("-", "").replaceFirst(Regex("(\\w{8})(\\w{4})(\\w{4})(\\w{4})(\\w{12})"), "$1-$2-$3-$4-$5"))
    }.getOrNull()

@HiltViewModel(assistedFactory = ExtraCastsViewModel.Factory::class)
class ExtraCastsViewModel
    @AssistedInject
    constructor(
        @param:AuthOkHttpClient private val okHttpClient: OkHttpClient,
        private val api: ApiClient,
        @Assisted private val itemId: UUID,
    ) : ViewModel() {
        @AssistedFactory
        interface Factory {
            fun create(itemId: UUID): ExtraCastsViewModel
        }

        private val _casts = MutableStateFlow<List<Pair<String, List<Person>>>>(emptyList())
        val casts: StateFlow<List<Pair<String, List<Person>>>> = _casts

        @OptIn(ExperimentalSerializationApi::class)
        private suspend fun fetch(): ExtraCastsDto? =
            withContext(WholphinDispatchers.IO) {
                val id = itemId.toString().replace("-", "")
                val url = api.baseUrl?.trimEnd('/')?.let { "$it/wholphin/details/$id" } ?: return@withContext null
                try {
                    okHttpClient.newCall(Request(url.toHttpUrl())).execute().use { res ->
                        if (res.isSuccessful) HomeSettingsService.jsonParser.decodeFromStream<ExtraCastsDto>(res.body.byteStream()) else null
                    }
                } catch (ex: Exception) {
                    Timber.w(ex, "Could not fetch extra casts")
                    null
                }
            }

        init {
            viewModelScope.launchIO {
                val dto = fetch() ?: return@launchIO
                _casts.value =
                    dto.casts.mapNotNull { cast ->
                        val people =
                            cast.people.mapNotNull { p ->
                                // Someone without a page in Jellyfin (a dubbing actor) still shows, by name
                                val pid = p.id?.let(::toUuid)
                                if (p.name.isBlank()) return@mapNotNull null
                                Person(
                                    id = pid ?: NO_PAGE,
                                    name = p.name,
                                    role = p.role,
                                    type = PersonKind.ACTOR,
                                    imageUrl = pid?.let { api.imageApi.getItemImageUrl(it, ImageType.PRIMARY) },
                                    favorite = false,
                                )
                            }
                        if (people.isEmpty()) null else cast.title to people
                    }
            }
        }
    }

@Composable
fun rememberExtraCasts(itemId: UUID): List<Pair<String, List<Person>>> {
    val viewModel: ExtraCastsViewModel =
        hiltViewModel<ExtraCastsViewModel, ExtraCastsViewModel.Factory>(
            key = "extracasts_$itemId",
            creationCallback = { it.create(itemId) },
        )
    val casts by viewModel.casts.collectAsState()
    return casts
}
