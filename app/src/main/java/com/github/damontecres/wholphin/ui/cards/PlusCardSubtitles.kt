package com.github.damontecres.wholphin.ui.cards

import android.content.Context
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.services.HomeSettingsService
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.decodeFromStream
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.model.api.BaseItemKind
import timber.log.Timber
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Wholphin+: under each movie or show poster, "🇺🇸 1976 · 7,8" (flag, year and FilmAffinity
 * rating; no rating if FilmAffinity has none). The server gives it for every title at once
 * (/wholphin/cards); it is asked once per session.
 */
object PlusCardSubtitles {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        @com.github.damontecres.wholphin.services.hilt.AuthOkHttpClient
        fun okHttpClient(): OkHttpClient

        fun apiClient(): ApiClient
    }

    @Serializable
    private data class CardsDto(
        val cards: Map<String, String> = emptyMap(),
    )

    private val _cards = MutableStateFlow<Map<String, String>>(emptyMap())
    val cards: StateFlow<Map<String, String>> = _cards
    private val started = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @OptIn(ExperimentalSerializationApi::class)
    fun ensureLoaded(context: Context) {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            try {
                val deps = EntryPointAccessors.fromApplication(context.applicationContext, Deps::class.java)
                val base = deps.apiClient().baseUrl?.trimEnd('/') ?: run { started.set(false); return@launch }
                deps.okHttpClient().newCall(Request.Builder().url("$base/wholphin/cards").build()).execute().use { res ->
                    if (res.isSuccessful) {
                        _cards.value = HomeSettingsService.jsonParser.decodeFromStream<CardsDto>(res.body.byteStream()).cards
                    } else {
                        started.set(false)
                    }
                }
            } catch (ex: Exception) {
                Timber.w(ex, "Card subtitles")
                started.set(false)
            }
        }
    }

    fun subtitle(
        item: BaseItem?,
        cards: Map<String, String>,
    ): String? {
        if (item == null || (item.type != BaseItemKind.MOVIE && item.type != BaseItemKind.SERIES)) return null
        return cards[item.id.toString().replace("-", "")]
    }
}
