package com.github.damontecres.wholphin.services

import com.github.damontecres.wholphin.services.hilt.AuthOkHttpClient
import com.github.damontecres.wholphin.util.WholphinDispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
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
 * Extra ratings offered by the server under the companion plugin path (/wholphin/ratings/{id}),
 * e.g. FilmAffinity, shown next to the star and the tomato.
 */
@Singleton
class ExtraRatingsApi
    @Inject
    constructor(
        @param:AuthOkHttpClient private val okHttpClient: OkHttpClient,
        private val api: ApiClient,
    ) {
        @OptIn(ExperimentalSerializationApi::class)
        suspend fun fetchExtraRatings(itemId: UUID): List<ExtraRating> =
            withContext(WholphinDispatchers.IO) {
                val id = itemId.toString().replace("-", "")
                val url = api.baseUrl?.trimEnd('/')?.let { "$it/wholphin/ratings/$id" } ?: return@withContext emptyList()
                try {
                    okHttpClient.newCall(Request(url.toHttpUrl())).execute().use { res ->
                        if (res.isSuccessful) {
                            HomeSettingsService.jsonParser.decodeFromStream<ExtraRatings>(res.body.byteStream()).ratings
                        } else {
                            emptyList()
                        }
                    }
                } catch (ex: Exception) {
                    Timber.w(ex, "Could not fetch extra ratings")
                    emptyList()
                }
            }
    }

@Serializable
data class ExtraRatings(
    val ratings: List<ExtraRating> = emptyList(),
)

/** A rating from another source, e.g. short = "FA", value = 7.4 */
@Serializable
data class ExtraRating(
    val source: String = "",
    val short: String = "",
    val value: Double = 0.0,
)

/** Extra details the server offers for an item (/wholphin/details/{id}): themes and countries */
@Singleton
class ItemExtrasApi
    @Inject
    constructor(
        @param:AuthOkHttpClient private val okHttpClient: OkHttpClient,
        private val api: ApiClient,
    ) {
        @OptIn(ExperimentalSerializationApi::class)
        suspend fun fetch(itemId: UUID): ItemExtras =
            withContext(WholphinDispatchers.IO) {
                val id = itemId.toString().replace("-", "")
                val url = api.baseUrl?.trimEnd('/')?.let { "$it/wholphin/details/$id" } ?: return@withContext ItemExtras()
                try {
                    okHttpClient.newCall(Request(url.toHttpUrl())).execute().use { res ->
                        if (res.isSuccessful) {
                            HomeSettingsService.jsonParser.decodeFromStream<ItemExtras>(res.body.byteStream())
                        } else {
                            ItemExtras()
                        }
                    }
                } catch (ex: Exception) {
                    Timber.w(ex, "Could not fetch item extras")
                    ItemExtras()
                }
            }
    }

@Serializable
data class ItemExtras(
    @kotlinx.serialization.SerialName("temas") val themes: List<String> = emptyList(),
    @kotlinx.serialization.SerialName("paises") val countries: List<String> = emptyList(),
    /** The flag of each country ("🇫🇷"), "" when there is none */
    @kotlinx.serialization.SerialName("banderas") val flags: List<String> = emptyList(),
    /** direccion, guion, musica, fotografia -> names */
    @kotlinx.serialization.SerialName("equipo") val crew: Map<String, List<String>> = emptyMap(),
    @kotlinx.serialization.SerialName("solo_vo") val onlyOriginal: Boolean = false,
    @kotlinx.serialization.SerialName("tipo") val kind: String? = null,
)
