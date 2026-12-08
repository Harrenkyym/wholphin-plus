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
