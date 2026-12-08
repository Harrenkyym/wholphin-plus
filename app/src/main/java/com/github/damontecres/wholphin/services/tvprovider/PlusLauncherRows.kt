package com.github.damontecres.wholphin.services.tvprovider

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.github.damontecres.wholphin.services.HomeSettingsService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.decodeFromStream
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import timber.log.Timber
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Wholphin+: what the launcher shows is what the home page recommends. The server's front page
 * (/portada/v1/home) gives the hero slides and the rows; the launcher gets "Destacados" (the hero)
 * and the first rows, each as a channel, refreshed every few minutes.
 */
object PlusLauncherRows {
    /** How often the launcher is brought up to date with the home page */
    const val REFRESH_MINUTES = 5L

    /** Channels besides "Destacados" */
    const val MAX_ROWS = 4

    /** Titles per channel */
    const val MAX_ITEMS = 20

    private const val REFRESH_WORK = "com.github.damontecres.wholphin.plus.launcher.refresh"

    @Serializable
    data class Slide(
        val itemId: String? = null,
    )

    @Serializable
    data class Row(
        val id: String = "",
        val titulo: String = "",
        val estilo: String = "",
        val items: List<String> = emptyList(),
    )

    @Serializable
    data class Home(
        val banner: List<Slide> = emptyList(),
        val filas: List<Row> = emptyList(),
    )

    data class LauncherRow(
        val key: String,
        val title: String,
        val ids: List<UUID>,
    )

    @OptIn(ExperimentalSerializationApi::class)
    suspend fun fetch(
        okHttpClient: OkHttpClient,
        baseUrl: String?,
    ): List<LauncherRow>? =
        withContext(Dispatchers.IO) {
            val base = baseUrl?.trimEnd('/') ?: return@withContext null
            try {
                okHttpClient.newCall(Request.Builder().url("$base/portada/v1/home").build()).execute().use { res ->
                    if (!res.isSuccessful) return@withContext null
                    val home = HomeSettingsService.jsonParser.decodeFromStream<Home>(res.body.byteStream())
                    buildList {
                        val hero = home.banner.mapNotNull { it.itemId?.toUUIDOrNull() }.distinct()
                        if (hero.isNotEmpty()) add(LauncherRow("plus_hero", "Destacados", hero.take(MAX_ITEMS)))
                        home.filas
                            .filter { it.items.isNotEmpty() && it.estilo != "nativa" }
                            .take(MAX_ROWS)
                            .forEachIndexed { i, r ->
                                val ids = r.items.mapNotNull { it.toUUIDOrNull() }.distinct().take(MAX_ITEMS)
                                if (ids.isNotEmpty()) add(LauncherRow("plus_row_$i", r.titulo, ids))
                            }
                    }
                }
            } catch (ex: Exception) {
                Timber.w(ex, "Launcher: front page")
                null
            }
        }

    /** Runs the launcher worker again in [REFRESH_MINUTES] (periodic work can't go below 15 min) */
    fun scheduleNext(
        context: Context,
        userId: String,
        serverId: String,
    ) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            REFRESH_WORK,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<TvProviderWorker>()
                .setInitialDelay(REFRESH_MINUTES, TimeUnit.MINUTES)
                .setInputData(
                    workDataOf(
                        TvProviderWorker.PARAM_USER_ID to userId,
                        TvProviderWorker.PARAM_SERVER_ID to serverId,
                    ),
                ).build(),
        )
    }
}
