package com.github.damontecres.wholphin.util

import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.Response
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.model.api.BaseItemDtoQueryResult
import org.jellyfin.sdk.model.api.request.GetItemsRequest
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

/** Pages a ticket's ids: each request carries only the ids of its page (the ticket goes first) */
object PlusIdsRequestHandler : RequestHandler<GetItemsRequest> {
    override fun prepare(
        request: GetItemsRequest,
        startIndex: Int,
        limit: Int,
        enableTotalRecordCount: Boolean,
    ): GetItemsRequest {
        val ticket = request.ids?.firstOrNull()
        val all = PlusIdLists.resolve(request.ids) ?: return request
        val end = minOf(all.size, startIndex + limit)
        val page = if (startIndex < end) all.subList(startIndex, end) else emptyList()
        return request.copy(
            ids = listOfNotNull(ticket) + page,
            startIndex = 0,
            limit = page.size,
            enableTotalRecordCount = false,
        )
    }

    override suspend fun execute(
        api: ApiClient,
        request: GetItemsRequest,
    ): Response<BaseItemDtoQueryResult> {
        val ids = request.ids.orEmpty()
        val total = PlusIdLists.resolve(ids.take(1))?.size
        if (total == null) return api.libraryApi.getItems(request)
        val page = ids.drop(1)
        if (page.isEmpty()) {
            return Response(BaseItemDtoQueryResult(items = emptyList(), totalRecordCount = total, startIndex = 0), 200, emptyMap())
        }
        val res = api.libraryApi.getItems(request.copy(ids = page))
        // Keep the order of the list (best rated first), whatever the server sorted by
        val order = page.withIndex().associate { (i, id) -> id to i }
        val items = res.content.items.sortedBy { order[it.id] ?: Int.MAX_VALUE }
        return Response(res.content.copy(items = items, totalRecordCount = total), res.status, res.headers)
    }
}
