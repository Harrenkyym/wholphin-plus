package com.github.damontecres.wholphin.ui.search

import android.content.Context
import com.github.damontecres.wholphin.services.HomeSettingsService
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.decodeFromStream
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import timber.log.Timber
import java.util.UUID

/**
 * Wholphin+: the server's search (/wholphin/search): Spanish, original and romanized titles,
 * without accents and with typos, in memory (instant, unlike Jellyfin's on a busy server).
 */
object PlusSearch {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        @com.github.damontecres.wholphin.services.hilt.AuthOkHttpClient
        fun okHttpClient(): OkHttpClient

        fun apiClient(): ApiClient
    }

    @Serializable
    private data class SimilarDto(
        @SerialName("la_tienes") val have: String? = null,
        val ids: List<String> = emptyList(),
    )

    @Serializable
    private data class ResultDto(
        @SerialName("titulos") val titles: List<String> = emptyList(),
        /** Not in the library: the ones like it that are ("No la tienes, pero tienes estas parecidas") */
        @SerialName("parecidas") val similar: SimilarDto? = null,
    )

    @Serializable
    data class Card(
        @SerialName("Id") val id: String,
        @SerialName("Name") val name: String = "",
        @SerialName("Type") val type: String? = null,
        @SerialName("ProductionYear") val year: Int? = null,
        @SerialName("ChildCount") val childCount: Int? = null,
        @SerialName("SeriesName") val seriesName: String? = null,
        @SerialName("SeriesId") val seriesId: String? = null,
        @SerialName("ParentIndexNumber") val season: Int? = null,
        @SerialName("IndexNumber") val episode: Int? = null,
        /** The poster's tag: the app caches it and Jellyfin serves the thumbnail already made */
        @SerialName("Tag") val tag: String? = null,
        /** Just added to the server (not yet in the local index) */
        @SerialName("Nuevo") val isNew: Boolean = false,
    )

    @Serializable
    data class Full(
        @SerialName("peliculas") val movies: List<Card> = emptyList(),
        @SerialName("series") val series: List<Card> = emptyList(),
        @SerialName("personas") val people: List<Card> = emptyList(),
        @SerialName("colecciones") val collections: List<Card> = emptyList(),
        @SerialName("episodios") val episodes: List<Card> = emptyList(),
    )

    /**
     * Everything the search shows for movies, shows, people and collections, from the server's
     * index in memory, with what each card needs (name, year): painted without asking Jellyfin,
     * which on a busy server takes seconds. Null if the server can't do it.
     */
    @OptIn(ExperimentalSerializationApi::class)
    suspend fun full(
        context: Context,
        query: String,
    ): Full? =
        withContext(Dispatchers.IO) {
            try {
                val deps = EntryPointAccessors.fromApplication(context.applicationContext, Deps::class.java)
                val base = deps.apiClient().baseUrl?.trimEnd('/') ?: return@withContext null
                val url =
                    "$base/wholphin/search".toHttpUrl().newBuilder()
                        .addQueryParameter("q", query)
                        .addQueryParameter("full", "1")
                        .build()
                val t0 = System.currentTimeMillis()
                deps.okHttpClient().newCall(Request(url)).execute().use { res ->
                    val r = if (res.isSuccessful) HomeSettingsService.jsonParser.decodeFromStream<Full>(res.body.byteStream()) else null
                    android.util.Log.i("PlusSearch", "full '$query' ${System.currentTimeMillis() - t0} ms")
                    r
                }
            } catch (ex: Exception) {
                Timber.w(ex, "Plus full search")
                null
            }
        }

    /** The card of a result, as Jellyfin would give it (images come by id) */
    fun toItem(
        card: Card,
        type: BaseItemKind,
    ): com.github.damontecres.wholphin.data.model.BaseItem? {
        val id = card.id.toUUIDOrNull() ?: return null
        return com.github.damontecres.wholphin.data.model.BaseItem(
            org.jellyfin.sdk.model.api.BaseItemDto(
                id = id,
                type = type,
                name = card.name,
                productionYear = card.year,
                childCount = card.childCount,
                seriesName = card.seriesName,
                seriesId = card.seriesId?.toUUIDOrNull(),
                parentIndexNumber = card.season,
                indexNumber = card.episode,
                imageTags = card.tag?.let { mapOf(org.jellyfin.sdk.model.api.ImageType.PRIMARY to it) },
            ),
            false,
        )
    }

    /** Ids of the titles of that kind, best first; null if the server can't search */
    @OptIn(ExperimentalSerializationApi::class)
    suspend fun ids(
        context: Context,
        query: String,
        type: BaseItemKind,
    ): List<UUID>? =
        withContext(Dispatchers.IO) {
            try {
                val deps = EntryPointAccessors.fromApplication(context.applicationContext, Deps::class.java)
                val base = deps.apiClient().baseUrl?.trimEnd('/') ?: return@withContext null
                val url =
                    "$base/wholphin/search".toHttpUrl().newBuilder()
                        .addQueryParameter("q", query)
                        .addQueryParameter("type", if (type == BaseItemKind.SERIES) "Series" else "Movie")
                        .build()
                deps.okHttpClient().newCall(Request(url)).execute().use { res ->
                    if (res.isSuccessful) {
                        HomeSettingsService.jsonParser.decodeFromStream<ResultDto>(res.body.byteStream()).let { r ->
                            r.titles.ifEmpty { listOfNotNull(r.similar?.have) + r.similar?.ids.orEmpty() }
                        }.mapNotNull { it.toUUIDOrNull() }
                    } else {
                        null
                    }
                }
            } catch (ex: Exception) {
                Timber.w(ex, "Plus search")
                null
            }
        }
}
