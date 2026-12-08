package com.github.damontecres.wholphin.ui.main

import android.content.Context
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.services.HomePageResolvedSettings
import com.github.damontecres.wholphin.util.HomeRowLoadingState
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.jellyfin.sdk.model.api.BaseItemDto
import timber.log.Timber
import java.io.File
import java.util.UUID

/**
 * Wholphin+: the home page as it was last shown, kept on disk. On opening, it is painted at once
 * (no waiting for the server) and then every row is asked again in the background and replaced
 * only if it changed, without flicker. A row whose definition changed is not taken from here.
 */
object PlusHomeCache {
    @Serializable
    data class CachedItem(
        val dto: BaseItemDto,
        val seriesPrimary: Boolean = false,
    )

    @Serializable
    data class CachedRow(
        val key: String,
        val items: List<CachedItem>,
    )

    @Serializable
    data class CachedHome(
        val rows: List<CachedRow> = emptyList(),
    )

    private val json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

    private fun file(
        context: Context,
        userId: UUID,
    ) = File(context.filesDir, "plus_home_$userId.json")

    private fun key(row: com.github.damontecres.wholphin.services.HomeRowConfigDisplay) = row.config.toString()

    /** The rows to paint right away, or null if nothing saved matches */
    fun load(
        context: Context,
        userId: UUID,
        settings: HomePageResolvedSettings,
    ): List<HomeRowLoadingState>? =
        try {
            val f = file(context, userId)
            if (!f.exists()) {
                null
            } else {
                val cached = json.decodeFromString<CachedHome>(f.readText()).rows.associateBy { it.key }
                var hits = 0
                val rows =
                    settings.rows.map { row ->
                        val c = cached[key(row)]
                        if (c != null) {
                            hits++
                            HomeRowLoadingState.Success(
                                row.title,
                                c.items.map { BaseItem(it.dto, it.seriesPrimary) },
                                row.config.viewOptions,
                                rowType = row.config,
                            )
                        } else {
                            HomeRowLoadingState.Pending(row.title)
                        }
                    }
                if (hits == 0) null else rows
            }
        } catch (ex: Exception) {
            Timber.w(ex, "Home cache: load")
            null
        }

    fun save(
        context: Context,
        userId: UUID,
        settings: HomePageResolvedSettings,
        rows: List<HomeRowLoadingState>,
    ) {
        try {
            val out =
                settings.rows.mapIndexedNotNull { i, row ->
                    val r = rows.getOrNull(i) as? HomeRowLoadingState.Success ?: return@mapIndexedNotNull null
                    CachedRow(key(row), r.items.filterNotNull().map { CachedItem(it.data, it.useSeriesForPrimary) })
                }
            val f = file(context, userId)
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(json.encodeToString(CachedHome.serializer(), CachedHome(out)))
            tmp.renameTo(f)
        } catch (ex: Exception) {
            Timber.w(ex, "Home cache: save")
        }
    }
}
