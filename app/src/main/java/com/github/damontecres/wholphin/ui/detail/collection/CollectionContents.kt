package com.github.damontecres.wholphin.ui.detail.collection

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.services.HomeSettingsService
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.decodeFromStream
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jellyfin.sdk.api.client.ApiClient
import java.util.UUID

@Serializable
private data class ContentsDto(
    @SerialName("texto") val text: String = "",
)

@EntryPoint
@InstallIn(SingletonComponent::class)
interface CollectionContentsEntryPoint {
    @com.github.damontecres.wholphin.services.hilt.AuthOkHttpClient
    fun okHttpClient(): OkHttpClient

    fun apiClient(): ApiClient
}

/** "12 películas, 3 documentales": what a collection holds, by kind (from /wholphin/contents/{id}) */
@OptIn(ExperimentalSerializationApi::class)
@Composable
fun CollectionContents(
    collectionId: UUID,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val text by produceState("", collectionId) {
        val ep = EntryPointAccessors.fromApplication(context.applicationContext, CollectionContentsEntryPoint::class.java)
        val base = ep.apiClient().baseUrl?.trimEnd('/') ?: return@produceState
        value =
            withContext(Dispatchers.IO) {
                try {
                    val url = "$base/wholphin/contents/" + collectionId.toString().replace("-", "")
                    ep.okHttpClient().newCall(Request.Builder().url(url).build()).execute().use { res ->
                        if (res.isSuccessful) HomeSettingsService.jsonParser.decodeFromStream<ContentsDto>(res.body.byteStream()).text else ""
                    }
                } catch (_: Exception) {
                    ""
                }
            }
    }
    if (text.isNotBlank()) {
        Text(text, style = MaterialTheme.typography.titleSmall, modifier = modifier)
    }
}
