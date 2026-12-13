package com.github.damontecres.wholphin.ui.search

import android.content.Context
import com.github.damontecres.wholphin.data.model.BaseItem
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import timber.log.Timber
import java.io.File
import java.text.Normalizer
import java.util.UUID

/**
 * Wholphin+: every title of the library in a compact list (about 370 KB, downloaded once and
 * again only when it changes, with its ETag; kept in the app's cache folder). Each letter typed is
 * matched here, on the device, in milliseconds: suggestions appear at once, without the network.
 * People, collections, episodes and typos still come from the server, behind.
 */
object PlusSearchIndex {
    data class Entry(
        val id: UUID,
        val type: BaseItemKind,
        val year: Int,
        val tag: String,
        val title: String,
        val names: List<String>,
    )

    @Volatile
    private var entries: List<Entry>? = null
    private val lock = Mutex()
    private val json = Json { ignoreUnknownKeys = true }

    fun norm(text: String): String =
        Normalizer
            .normalize(text, Normalizer.Form.NFKD)
            .replace(Regex("\\p{Mn}+"), "")
            .lowercase()
            .replace("&", " y ")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()

    private fun parse(text: String): List<Entry> =
        json.parseToJsonElement(text).jsonArray.mapNotNull { row ->
            val a = row as? JsonArray ?: return@mapNotNull null
            val id = a[0].jsonPrimitive.contentOrNull?.toUUIDOrNull() ?: return@mapNotNull null
            Entry(
                id = id,
                type = if (a[1].jsonPrimitive.contentOrNull == "S") BaseItemKind.SERIES else BaseItemKind.MOVIE,
                year = a[2].jsonPrimitive.intOrNull ?: 0,
                tag = a[3].jsonPrimitive.contentOrNull.orEmpty(),
                title = a[5].jsonPrimitive.contentOrNull.orEmpty(),
                names = a.drop(6).mapNotNull { it.jsonPrimitive.contentOrNull },
            )
        }

    /** The index, from memory, from the cache file or the server (only if it changed) */
    suspend fun load(context: Context): List<Entry>? =
        lock.withLock {
            entries?.let { return@withLock it }
            withContext(Dispatchers.IO) {
                val dir = File(context.cacheDir, "plus_search").apply { mkdirs() }
                val file = File(dir, "index.json")
                val etagFile = File(dir, "index.etag")
                val cached = if (file.exists()) runCatching { parse(file.readText()) }.getOrNull() else null
                try {
                    val deps = EntryPointAccessors.fromApplication(context.applicationContext, PlusSearch.Deps::class.java)
                    val base = deps.apiClient().baseUrl?.trimEnd('/')
                    if (base != null) {
                        val req =
                            Request
                                .Builder()
                                .url("$base/wholphin/search/index".toHttpUrl())
                                .apply { if (cached != null && etagFile.exists()) header("If-None-Match", etagFile.readText()) }
                                .build()
                        deps.okHttpClient().newCall(req).execute().use { res ->
                            if (res.code == 200) {
                                val text = res.body.string()
                                val parsed = parse(text)
                                file.writeText(text)
                                res.header("ETag")?.let { etagFile.writeText(it) }
                                entries = parsed
                                return@withContext parsed
                            }
                        }
                    }
                } catch (ex: Exception) {
                    Timber.w(ex, "Plus search index")
                }
                entries = cached
                cached
            }
        }

    /** Forget the copy in memory so the next search checks the server (new titles) */
    fun refreshLater() {
        entries = null
    }

    /** 3 = starts the same · 2 = a word starts the same · 1 = has every word · 0 = no */
    private fun score(
        e: Entry,
        q: String,
        words: List<String>,
    ): Int {
        var best = 0
        for (n in e.names) {
            if (n.startsWith(q)) return 3
            if (n.contains(" $q")) {
                best = maxOf(best, 2)
            } else if (best < 1 && words.all { n.contains(it) }) {
                best = 1
            }
        }
        return best
    }

    /**
     * Matches of [query], most relevant first; within the same group what was already shown
     * ([previous]) keeps its place and new ones go after it, so the list does not jump.
     */
    fun match(
        entries: List<Entry>,
        query: String,
        previous: List<UUID>,
        limit: Int = 60,
    ): List<Entry> {
        val q = norm(query)
        if (q.isEmpty()) return emptyList()
        val words = q.split(" ")
        val pos = previous.withIndex().associate { it.value to it.index }
        val found = ArrayList<Pair<Entry, Int>>()
        for (e in entries) {
            val s = score(e, q, words)
            if (s > 0) {
                found.add(e to s)
                if (found.size >= 400) break
            }
        }
        return found
            .sortedWith(compareBy<Pair<Entry, Int>>({ -it.second }, { pos[it.first.id] ?: Int.MAX_VALUE }))
            .take(limit)
            .map { it.first }
    }

    fun toItem(e: Entry): BaseItem =
        BaseItem(
            BaseItemDto(
                id = e.id,
                type = e.type,
                name = e.title,
                productionYear = e.year.takeIf { it > 0 },
                imageTags = e.tag.takeIf { it.isNotEmpty() }?.let { mapOf(ImageType.PRIMARY to it) },
            ),
            false,
        )
}
