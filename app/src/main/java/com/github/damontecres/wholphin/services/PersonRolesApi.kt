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
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import timber.log.Timber
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A person's titles by role ("Actor", "Director", "Writer"...) as the companion plugin path
 * offers them (/wholphin/person?name=...). Much faster than asking the server per role on big
 * libraries; empty if the server does not offer it.
 */
@Singleton
class PersonRolesApi
    @Inject
    constructor(
        @param:AuthOkHttpClient private val okHttpClient: OkHttpClient,
        private val api: ApiClient,
    ) {
        @OptIn(ExperimentalSerializationApi::class)
        suspend fun fetchRoles(name: String): List<PersonRoleIds> =
            withContext(WholphinDispatchers.IO) {
                val base = api.baseUrl?.trimEnd('/') ?: return@withContext emptyList()
                val url =
                    base
                        .plus("/wholphin/person")
                        .toHttpUrl()
                        .newBuilder()
                        .addQueryParameter("name", name)
                        .build()
                try {
                    okHttpClient.newCall(Request(url)).execute().use { res ->
                        if (res.isSuccessful) {
                            HomeSettingsService.jsonParser
                                .decodeFromStream<PersonRolesDto>(res.body.byteStream())
                                .roles
                                .map { r -> PersonRoleIds(r.role, r.ids.mapNotNull { it.toUUIDOrNull() }) }
                        } else {
                            emptyList()
                        }
                    }
                } catch (ex: Exception) {
                    Timber.w(ex, "Could not fetch person roles")
                    emptyList()
                }
            }
    }

/** Jellyfin person type (e.g. "Actor") and the ids of the person's titles with that role */
data class PersonRoleIds(
    val role: String,
    val ids: List<UUID>,
)

@Serializable
data class PersonRolesDto(
    val roles: List<PersonRoleDto> = emptyList(),
)

@Serializable
data class PersonRoleDto(
    val role: String,
    val ids: List<String> = emptyList(),
)
