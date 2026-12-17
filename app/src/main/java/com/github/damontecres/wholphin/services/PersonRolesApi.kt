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
        suspend fun fetchRoles(
            name: String,
            id: UUID? = null,
        ): PersonRoles =
            withContext(WholphinDispatchers.IO) {
                val base = api.baseUrl?.trimEnd('/') ?: return@withContext PersonRoles()
                val url =
                    base
                        .plus("/wholphin/person")
                        .toHttpUrl()
                        .newBuilder()
                        .addQueryParameter("name", name)
                        // The person's own id: two people can share a name
                        .addQueryParameter("id", id?.toString().orEmpty())
                        .build()
                try {
                    okHttpClient.newCall(Request(url)).execute().use { res ->
                        if (res.isSuccessful) {
                            val dto = HomeSettingsService.jsonParser.decodeFromStream<PersonRolesDto>(res.body.byteStream())
                            PersonRoles(
                                dto.roles.map { r ->
                                    PersonRoleIds(
                                        r.role,
                                        r.ids.mapNotNull { it.toUUIDOrNull() },
                                        r.label,
                                        r.characters.mapNotNull { (k, v) -> k.toUUIDOrNull()?.let { it to v } }.toMap(),
                                    )
                                },
                                dto.complete,
                                dto.ordered,
                                dto.pending,
                            )
                        } else {
                            PersonRoles()
                        }
                    }
                } catch (ex: Exception) {
                    Timber.w(ex, "Could not fetch person roles")
                    PersonRoles()
                }
            }
    }

/**
 * A person's titles by role; [complete] means every role is there (including "Other"), so there is
 * no need to ask the server role by role.
 */
data class PersonRoles(
    val roles: List<PersonRoleIds> = emptyList(),
    val complete: Boolean = false,
    /** The rows already come in the order to show them */
    val ordered: Boolean = false,
    /** The server is still working out the slow part: worth asking again in a moment */
    val pending: Boolean = false,
)

/** Jellyfin person type (e.g. "Actor", or "Other") and the ids of the person's titles with that role */
data class PersonRoleIds(
    val role: String,
    val ids: List<UUID>,
    /** The row's title as the server names it ("Sale en", "Bandas sonoras", "Fotografía"...) */
    val label: String? = null,
    /** Who they play in each title */
    val characters: Map<UUID, String> = emptyMap(),
)

@Serializable
data class PersonRolesDto(
    val roles: List<PersonRoleDto> = emptyList(),
    val complete: Boolean = false,
    val ordered: Boolean = false,
    val pending: Boolean = false,
)

@Serializable
data class PersonRoleDto(
    val role: String,
    val ids: List<String> = emptyList(),
    val label: String? = null,
    val characters: Map<String, String> = emptyMap(),
)
