package com.github.damontecres.wholphin.services

import android.content.Context
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.decodeFromStream
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import timber.log.Timber
import java.util.UUID

/**
 * Wholphin+: the next movie of a saga that the user hasn't seen (/wholphin/sagas/next/{id}),
 * shown when a movie of a saga ends.
 */
object PlusSagas {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        @com.github.damontecres.wholphin.services.hilt.AuthOkHttpClient
        fun okHttpClient(): OkHttpClient

        fun apiClient(): ApiClient
    }

    @Serializable
    private data class NextDto(
        val id: String? = null,
    )

    @OptIn(ExperimentalSerializationApi::class)
    suspend fun next(
        context: Context,
        movieId: UUID,
    ): UUID? =
        withContext(Dispatchers.IO) {
            try {
                val deps = EntryPointAccessors.fromApplication(context.applicationContext, Deps::class.java)
                val base = deps.apiClient().baseUrl?.trimEnd('/') ?: return@withContext null
                val url = "$base/wholphin/sagas/next/" + movieId.toString().replace("-", "")
                deps.okHttpClient().newCall(Request.Builder().url(url).build()).execute().use { res ->
                    if (res.isSuccessful) {
                        HomeSettingsService.jsonParser.decodeFromStream<NextDto>(res.body.byteStream()).id?.toUUIDOrNull()
                    } else {
                        null
                    }
                }
            } catch (ex: Exception) {
                Timber.w(ex, "Next in saga")
                null
            }
        }
}
