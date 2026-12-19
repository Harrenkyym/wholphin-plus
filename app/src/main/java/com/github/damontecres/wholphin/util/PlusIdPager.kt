package com.github.damontecres.wholphin.util

import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.Response
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.model.api.BaseItemDtoQueryResult
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import timber.log.Timber
import java.util.UUID

/**
 * Long lists of ids (the results of the server's filter, a big theme) cannot go in one request:
 * thousands of ids make the URL too long and the server drops the connection. The list is kept
 * here under one made-up id ("ticket"), which is all the filter and the navigation carry; the
 * grid then asks the server only for the ids of the page it shows.
 */
object PlusIdLists {
    // Only the last few lists are kept (each can hold thousands of ids): without a limit every
    // filter or theme opened stayed in memory until the app closed
    private const val KEEP = 12
    private val lists =
        java.util.Collections.synchronizedMap(
            object : LinkedHashMap<UUID, List<UUID>>(16, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<UUID, List<UUID>>?) = size > KEEP
            },
        )

    /** Lists up to this size still go in the request as they are */
    const val DIRECT_MAX = 150

    /** The ids to put in a filter: the list itself if short, else a ticket for it */
    fun idsForFilter(ids: List<UUID>): List<UUID> {
        if (ids.size <= DIRECT_MAX) return ids
        val ticket = UUID.nameUUIDFromBytes(("plus-ids:" + ids.joinToString(",")).toByteArray())
        lists[ticket] = ids
        return listOf(ticket)
    }

    fun resolve(ids: Collection<UUID>?): List<UUID>? = ids?.singleOrNull()?.let { lists[it] }

    fun isTicket(ids: Collection<UUID>?): Boolean = resolve(ids) != null
}

/**
 * Wholphin+: what each title is sorted by, from the front page server (/wholphin/sortkeys): FilmAffinity,
 * IMDb and Rotten Tomatoes ratings, release date, country, title, runtime and date added. Jellyfin cannot
 * sort by IMDb or country, nor sort a list of ids; with these the app sorts any list itself.
 */
object PlusSortKeys {
    /** IMDb and country have no sort in Jellyfin: two sorts it never uses in these lists stand for them */
    val IMDB = ItemSortBy.VIDEO_BIT_RATE
    val COUNTRY = ItemSortBy.STUDIO

    @Volatile private var keys: Map<String, JsonArray> = emptyMap()

    @Volatile private var fetchedAt = 0L
    private val mutex = Mutex()

    fun position(sort: ItemSortBy?): Int? =
        when (sort) {
            ItemSortBy.COMMUNITY_RATING -> 0
            IMDB -> 1
            ItemSortBy.CRITIC_RATING -> 2
            ItemSortBy.PREMIERE_DATE, ItemSortBy.PRODUCTION_YEAR -> 3
            COUNTRY -> 4
            ItemSortBy.SORT_NAME, ItemSortBy.NAME -> 5
            ItemSortBy.RUNTIME -> 6
            ItemSortBy.DATE_CREATED -> 7
            else -> null
        }

    fun needsApp(sort: ItemSortBy?) = sort == IMDB || sort == COUNTRY

    suspend fun get(api: ApiClient): Map<String, JsonArray> =
        mutex.withLock {
            if (keys.isNotEmpty() && System.currentTimeMillis() - fetchedAt < 3_600_000) return keys
            val base = api.baseUrl?.trimEnd('/') ?: return keys
            try {
                withContext(Dispatchers.IO) {
                    val conn = java.net.URL("$base/wholphin/sortkeys").openConnection() as java.net.HttpURLConnection
                    conn.setRequestProperty("Authorization", "MediaBrowser Token=\"${api.accessToken}\"")
                    conn.connectTimeout = 15_000
                    conn.readTimeout = 30_000
                    conn.inputStream.use { input ->
                        val root = Json.parseToJsonElement(input.readBytes().decodeToString()).jsonObject
                        keys = root["items"]?.jsonObject?.mapValues { it.value.jsonArray }.orEmpty()
                        fetchedAt = System.currentTimeMillis()
                    }
                }
            } catch (ex: Exception) {
                Timber.w(ex, "Could not fetch the sort keys")
            }
            keys
        }

    /** [ids] in the order of [sort]; titles without the value go last, as they came */
    fun sort(
        ids: List<UUID>,
        sort: ItemSortBy?,
        order: SortOrder?,
        keys: Map<String, JsonArray>,
    ): List<UUID> {
        val pos = position(sort) ?: return ids
        val sign = if (order == SortOrder.DESCENDING) -1 else 1
        val collator = java.text.Collator.getInstance(java.util.Locale("es", "ES"))

        fun value(id: UUID): JsonPrimitive? =
            keys[id.toString().replace("-", "")]?.getOrNull(pos)?.let { it as? JsonPrimitive }?.takeIf { it !is JsonNull }
        val withValue = ids.mapNotNull { id -> value(id)?.let { id to it } }
        val without = ids.filter { value(it) == null }
        val sorted =
            withValue.sortedWith { a, b ->
                val x = a.second
                val y = b.second
                val c =
                    if (x.isString || y.isString) {
                        collator.compare(x.content, y.content)
                    } else {
                        (x.doubleOrNull ?: 0.0).compareTo(y.doubleOrNull ?: 0.0)
                    }
                c * sign
            }
        return sorted.map { it.first } + without
    }
}

/**
 * Pages a list the app sorts itself: a ticket's ids (themes, the filter) or, sorted by IMDb or country,
 * a whole library or genre (its ids are fetched once, sorted, and then asked a page at a time).
 */
object PlusIdsRequestHandler : RequestHandler<GetItemsRequest> {
    private val cache =
        java.util.Collections.synchronizedMap(
            object : LinkedHashMap<Int, List<UUID>>(8, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, List<UUID>>?) = size > 4
            },
        )

    override fun prepare(
        request: GetItemsRequest,
        startIndex: Int,
        limit: Int,
        enableTotalRecordCount: Boolean,
    ): GetItemsRequest = request.copy(startIndex = startIndex, limit = limit, enableTotalRecordCount = false)

    private suspend fun ordered(
        api: ApiClient,
        request: GetItemsRequest,
    ): List<UUID> {
        val sort = request.sortBy?.firstOrNull()
        val order = request.sortOrder?.firstOrNull()
        val key = request.copy(startIndex = null, limit = null, enableTotalRecordCount = null).hashCode()
        cache[key]?.let { return it }
        val ticketIds = PlusIdLists.resolve(request.ids)
        val all =
            ticketIds ?: api.libraryApi
                .getItems(
                    request.copy(
                        startIndex = null,
                        limit = null,
                        fields = emptyList(),
                        enableImages = false,
                        enableUserData = false,
                        enableTotalRecordCount = false,
                        sortBy = listOf(ItemSortBy.SORT_NAME),
                        sortOrder = listOf(SortOrder.ASCENDING),
                    ),
                ).content.items
                .map { it.id }
        val sorted = if (PlusSortKeys.position(sort) != null) PlusSortKeys.sort(all, sort, order, PlusSortKeys.get(api)) else all
        cache[key] = sorted
        return sorted
    }

    override suspend fun execute(
        api: ApiClient,
        request: GetItemsRequest,
    ): Response<BaseItemDtoQueryResult> {
        val all = ordered(api, request)
        val start = request.startIndex ?: 0
        val end = minOf(all.size, start + (request.limit ?: all.size))
        val page = if (start < end) all.subList(start, end) else emptyList()
        if (page.isEmpty()) {
            return Response(BaseItemDtoQueryResult(items = emptyList(), totalRecordCount = all.size, startIndex = start), 200, emptyMap())
        }
        val res =
            api.libraryApi.getItems(
                request.copy(
                    ids = page,
                    startIndex = 0,
                    limit = page.size,
                    sortBy = null,
                    sortOrder = null,
                    enableTotalRecordCount = false,
                ),
            )
        val position = page.withIndex().associate { (i, id) -> id to i }
        val items = res.content.items.sortedBy { position[it.id] ?: Int.MAX_VALUE }
        return Response(res.content.copy(items = items, totalRecordCount = all.size, startIndex = start), res.status, res.headers)
    }
}
