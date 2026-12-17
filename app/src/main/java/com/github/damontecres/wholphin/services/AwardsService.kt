package com.github.damontecres.wholphin.services

import com.github.damontecres.wholphin.services.hilt.AuthOkHttpClient
import com.github.damontecres.wholphin.util.WholphinDispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.decodeFromStream
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jellyfin.sdk.api.client.ApiClient
import timber.log.Timber
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads the awards of an item from a server plugin that offers them at `/Premios/...` (the
 * "Premios" plugin): one entry per award, edition and category, with whether it won and links to
 * the matching collections. If the server has no such plugin, every call returns null.
 */
@Singleton
class AwardsService
    @Inject
    constructor(
        @param:AuthOkHttpClient private val okHttpClient: OkHttpClient,
        private val api: ApiClient,
    ) {
        private val json get() = HomeSettingsService.jsonParser

        @Volatile
        private var config: AwardsConfig? = null

        private fun url(path: String): String? = api.baseUrl?.let { it.trimEnd('/') + "/Premios/" + path }

        @OptIn(ExperimentalSerializationApi::class)
        private suspend inline fun <reified T> get(path: String): T? =
            withContext(WholphinDispatchers.IO) {
                val url = url(path) ?: return@withContext null
                try {
                    okHttpClient.newCall(Request(url.toHttpUrl())).execute().use { res ->
                        if (res.isSuccessful) json.decodeFromStream<T>(res.body.byteStream()) else null
                    }
                } catch (ex: Exception) {
                    Timber.w(ex, "Awards plugin: %s", path)
                    null
                }
            }

        suspend fun config(): AwardsConfig? = config ?: get<AwardsConfig>("Config")?.also { config = it }

        suspend fun itemAwards(itemId: UUID): ItemAwards? = get("Items/" + itemId.toString().replace("-", ""))

        /**
         * Nominations of an award edition collection (e.g. "Óscar 2025"): for each title, its
         * categories and whether it won each one. Null if the plugin does not offer it.
         */
        suspend fun collectionNominations(collectionId: UUID): CollectionNominations? =
            get("Colecciones/" + collectionId.toString().replace("-", "") + "/Candidaturas")

        private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20")

        /** The awards view (no collections): every award with titles in the library */
        suspend fun viewAwards(): AwardsView? = get("Vista")

        /** The editions of [award], newest first */
        suspend fun viewEditions(award: String): AwardEditionsView? = get("Vista?premio=" + enc(award))

        /** One edition: its categories (in the award's order) and its titles, most wins first */
        suspend fun viewEdition(
            award: String,
            edition: String,
        ): AwardEditionView? = get("Vista?premio=" + enc(award) + "&edicion=" + enc(edition))

        /**
         * Who was nominated in each category of an edition, one entry per person (or song), from the
         * front page server. Empty if the server does not offer it.
         */
        @OptIn(ExperimentalSerializationApi::class)
        suspend fun nominees(
            award: String,
            edition: String,
        ): Map<String, List<Nominee>> =
            withContext(WholphinDispatchers.IO) {
                val base = api.baseUrl?.trimEnd('/') ?: return@withContext emptyMap()
                try {
                    okHttpClient
                        .newCall(Request("$base/wholphin/nominees?award=${enc(award)}&edition=${enc(edition)}".toHttpUrl()))
                        .execute()
                        .use { res ->
                            if (res.isSuccessful) json.decodeFromStream<NomineesDto>(res.body.byteStream()).nominees else emptyMap()
                        }
                } catch (ex: Exception) {
                    Timber.w(ex, "Nominees of %s %s", award, edition)
                    emptyMap()
                }
            }

        /** Winners (ids in "N" format) of an award category collection; empty for any other collection */
        suspend fun collectionWinners(collectionId: UUID): List<String> =
            get<CollectionWinnersDto>("Colecciones/" + collectionId.toString().replace("-", "") + "/Ganadoras")
                ?.winners
                .orEmpty()
    }

@Serializable
data class NomineesDto(
    val nominees: Map<String, List<Nominee>> = emptyMap(),
)

/** A nominated person, or a song with its performer in [extra]; [name] is empty when it is the film itself */
@Serializable
data class Nominee(
    val id: String,
    val name: String = "",
    val extra: String = "",
    val won: Boolean = false,
)

@Serializable
data class AwardsConfig(
    @SerialName("MostrarBloqueFicha") val showOnDetails: Boolean = true,
    @SerialName("TituloBloque") val title: String = "Awards",
    @SerialName("MostrarBanda") val showWinnerBand: Boolean = true,
    @SerialName("TextoBanda") val winnerBandText: String = "WINNER",
)

@Serializable
data class ItemAwards(
    @SerialName("ItemId") val itemId: String,
    @SerialName("Premios") val awards: List<Award> = emptyList(),
    @SerialName("EsCategoria") val isCategory: Boolean = false,
    @SerialName("Ganadoras") val winners: List<String> = emptyList(),
)

@Serializable
data class Award(
    @SerialName("Nombre") val name: String,
    @SerialName("Edicion") val edition: String = "",
    @SerialName("Categoria") val category: String = "",
    @SerialName("Ganadora") val won: Boolean = false,
    @SerialName("ColeccionId") val collectionId: String? = null,
    @SerialName("EdicionId") val editionId: String? = null,
    @SerialName("PremioId") val awardId: String? = null,
    /** Who was nominated in a performance category ("Emma Stone") */
    @SerialName("Interpretes") val performers: List<String> = emptyList(),
    /** A list (AFI, NBR...): being on it is neither a win nor a nomination */
    @SerialName("EsLista") val isList: Boolean = false,
    /** The edition ("Óscar 1961") is a collection: open it as one, the same page as from the awards library */
    @SerialName("EdicionEsColeccion") val editionIsCollection: Boolean = false,
) {
    /** "Mejor actriz principal (Emma Stone)" */
    val label: String
        get() = if (performers.isEmpty()) category else "$category (${performers.joinToString(", ")})"
}

@Serializable
data class CollectionWinnersDto(
    @SerialName("Ganadoras") val winners: List<String> = emptyList(),
)

@Serializable
data class CollectionNominations(
    @SerialName("Categorias") val categories: List<String> = emptyList(),
    @SerialName("Elementos") val items: List<NominatedItem> = emptyList(),
)

@Serializable
data class NominatedItem(
    @SerialName("ItemId") val itemId: String,
    @SerialName("Categorias") val categories: List<NominatedCategory> = emptyList(),
)

@Serializable
data class NominatedCategory(
    @SerialName("Categoria") val category: String,
    @SerialName("Ganadora") val won: Boolean = false,
    /** Who, in a performance category ("Mikey Madison") */
    @SerialName("Interpretes") val performers: List<String> = emptyList(),
)

@Serializable
data class AwardsView(
    @SerialName("Premios") val awards: List<AwardSummary> = emptyList(),
)

@Serializable
data class AwardSummary(
    @SerialName("Nombre") val name: String,
    @SerialName("Tipo") val type: String = "",
    @SerialName("Ediciones") val editions: Int = 0,
    @SerialName("Titulos") val titles: Int = 0,
)

@Serializable
data class AwardEditionsView(
    @SerialName("Premio") val award: String = "",
    @SerialName("Descripcion") val description: String = "",
    @SerialName("Ediciones") val editions: List<EditionSummary> = emptyList(),
)

@Serializable
data class EditionSummary(
    @SerialName("Edicion") val edition: String,
    @SerialName("Titulos") val titles: Int = 0,
    @SerialName("Ganadoras") val winners: Int = 0,
)

@Serializable
data class AwardEditionView(
    @SerialName("Premio") val award: String = "",
    @SerialName("Edicion") val edition: String = "",
    @SerialName("Descripcion") val description: String = "",
    @SerialName("Categorias") val categories: List<String> = emptyList(),
    @SerialName("Elementos") val items: List<NominatedItem> = emptyList(),
)
