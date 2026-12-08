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
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Themes offered by the server under the companion plugin path (/wholphin/themes), e.g.
 * FilmAffinity subgenres, for the libraries' "Themes" tab.
 */
@Singleton
class ServerThemesApi
    @Inject
    constructor(
        @param:AuthOkHttpClient private val okHttpClient: OkHttpClient,
        private val api: ApiClient,
    ) {
        /** Each theme with the ids of its titles of [type] ("Movie" or "Series"), best first; empty if none */
        @OptIn(ExperimentalSerializationApi::class)
        suspend fun fetchThemes(type: String): List<ServerTheme> =
            withContext(WholphinDispatchers.IO) {
                val url = api.baseUrl?.trimEnd('/')?.let { "$it/wholphin/themes?type=$type" } ?: return@withContext emptyList()
                try {
                    okHttpClient.newCall(Request(url.toHttpUrl())).execute().use { res ->
                        if (res.isSuccessful) {
                            HomeSettingsService.jsonParser.decodeFromStream<ServerThemes>(res.body.byteStream()).themes
                        } else {
                            emptyList()
                        }
                    }
                } catch (ex: Exception) {
                    Timber.w(ex, "Could not fetch themes")
                    emptyList()
                }
            }
    }

@Serializable
data class ServerThemes(
    val themes: List<ServerTheme> = emptyList(),
)

@Serializable
data class ServerTheme(
    val name: String,
    val ids: List<String> = emptyList(),
)
