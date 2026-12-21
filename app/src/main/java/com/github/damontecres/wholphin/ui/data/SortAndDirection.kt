package com.github.damontecres.wholphin.ui.data

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.github.damontecres.wholphin.R
import kotlinx.serialization.Serializable
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.CollectionType
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.SortOrder

@Serializable
data class SortAndDirection(
    val sort: ItemSortBy,
    val direction: SortOrder,
) {
    fun flip() = copy(direction = direction.flip())

    companion object {
        val DEFAULT =
            SortAndDirection(
                ItemSortBy.SORT_NAME,
                SortOrder.ASCENDING,
            )
    }
}

fun SortOrder.flip() = if (this == SortOrder.ASCENDING) SortOrder.DESCENDING else SortOrder.ASCENDING

/** Convert the count preceding a letter in ascending order to a descending list index. */
fun descendingLetterPosition(
    before: Int,
    total: Int,
): Int = (total - before).coerceIn(0, (total - 1).coerceAtLeast(0))

/** Resolve a letter count against the displayed sort order and item count. */
fun SortAndDirection.letterPosition(
    before: Int,
    total: Int,
): Int =
    if (sort == ItemSortBy.SORT_NAME && direction == SortOrder.DESCENDING) {
        descendingLetterPosition(before, total)
    } else {
        before
    }

val MovieSortOptions =
    // Wholphin+ (Jaime 19-12): without «Clasificación parental» and «Aleatorio»
    listOf(
        ItemSortBy.SORT_NAME,
        ItemSortBy.PREMIERE_DATE,
        ItemSortBy.DATE_CREATED,
        ItemSortBy.DATE_PLAYED,
        ItemSortBy.COMMUNITY_RATING,
        ItemSortBy.CRITIC_RATING,
        // Wholphin+: IMDb rating and country (the app sorts by them, see PlusSortKeys)
        com.github.damontecres.wholphin.util.PlusSortKeys.IMDB,
        com.github.damontecres.wholphin.util.PlusSortKeys.COUNTRY,
        ItemSortBy.RUNTIME,
        ItemSortBy.PLAY_COUNT,
        ItemSortBy.RANDOM,
    )

val SeriesSortOptions =
    // Wholphin+ (Jaime 19-12): without «Clasificación parental» and «Aleatorio»
    listOf(
        ItemSortBy.SORT_NAME,
        ItemSortBy.PREMIERE_DATE,
        ItemSortBy.DATE_CREATED,
        ItemSortBy.DATE_LAST_CONTENT_ADDED,
        ItemSortBy.SERIES_DATE_PLAYED,
        ItemSortBy.COMMUNITY_RATING,
        ItemSortBy.CRITIC_RATING,
        // Wholphin+: IMDb rating and country (the app sorts by them, see PlusSortKeys)
        com.github.damontecres.wholphin.util.PlusSortKeys.IMDB,
        com.github.damontecres.wholphin.util.PlusSortKeys.COUNTRY,
        ItemSortBy.RANDOM,
    )

val EpisodeSortOptions =
    listOf(
        ItemSortBy.SORT_NAME,
        ItemSortBy.PREMIERE_DATE,
        ItemSortBy.DATE_CREATED,
        ItemSortBy.DATE_PLAYED,
        ItemSortBy.AIRED_EPISODE_ORDER,
        ItemSortBy.COMMUNITY_RATING,
        ItemSortBy.CRITIC_RATING,
        ItemSortBy.OFFICIAL_RATING,
        ItemSortBy.RUNTIME,
        ItemSortBy.PLAY_COUNT,
        ItemSortBy.RANDOM,
    )

val VideoSortOptions =
    listOf(
        ItemSortBy.SORT_NAME,
        ItemSortBy.PREMIERE_DATE,
        ItemSortBy.DATE_CREATED,
        ItemSortBy.DATE_PLAYED,
        ItemSortBy.COMMUNITY_RATING,
        ItemSortBy.CRITIC_RATING,
        ItemSortBy.OFFICIAL_RATING,
        ItemSortBy.RUNTIME,
        ItemSortBy.PLAY_COUNT,
        ItemSortBy.RANDOM,
    )

val PlaylistSortOptions =
    listOf(
        ItemSortBy.DEFAULT,
        ItemSortBy.SORT_NAME,
        ItemSortBy.PREMIERE_DATE,
        ItemSortBy.DATE_CREATED,
        ItemSortBy.DATE_PLAYED,
        ItemSortBy.COMMUNITY_RATING,
        ItemSortBy.CRITIC_RATING,
        ItemSortBy.OFFICIAL_RATING,
        ItemSortBy.RUNTIME,
        ItemSortBy.PLAY_COUNT,
        ItemSortBy.RANDOM,
    )

val BoxSetSortOptions =
    listOf(
        ItemSortBy.DEFAULT,
        ItemSortBy.SORT_NAME,
        ItemSortBy.PREMIERE_DATE,
        ItemSortBy.DATE_CREATED,
        ItemSortBy.DATE_PLAYED,
        ItemSortBy.COMMUNITY_RATING,
        ItemSortBy.CRITIC_RATING,
        ItemSortBy.OFFICIAL_RATING,
        ItemSortBy.RUNTIME,
        ItemSortBy.PLAY_COUNT,
        ItemSortBy.RANDOM,
    )

val AlbumSortOptions =
    listOf(
        ItemSortBy.SORT_NAME,
        ItemSortBy.PREMIERE_DATE,
        ItemSortBy.DATE_CREATED,
        ItemSortBy.DATE_PLAYED,
        ItemSortBy.ALBUM_ARTIST,
        ItemSortBy.COMMUNITY_RATING,
        ItemSortBy.CRITIC_RATING,
        ItemSortBy.RANDOM,
    )

val ArtistSortOptions =
    listOf(
        ItemSortBy.SORT_NAME,
        ItemSortBy.PREMIERE_DATE,
        ItemSortBy.DATE_CREATED,
        ItemSortBy.DATE_PLAYED,
        ItemSortBy.COMMUNITY_RATING,
        ItemSortBy.CRITIC_RATING,
        ItemSortBy.RANDOM,
    )

val SongSortOptions =
    listOf(
        ItemSortBy.SORT_NAME,
        ItemSortBy.PREMIERE_DATE,
        ItemSortBy.ALBUM,
        ItemSortBy.ALBUM_ARTIST,
        ItemSortBy.ARTIST,
        ItemSortBy.DATE_CREATED,
        ItemSortBy.DATE_PLAYED,
        ItemSortBy.COMMUNITY_RATING,
        ItemSortBy.CRITIC_RATING,
        ItemSortBy.PLAY_COUNT,
        ItemSortBy.RUNTIME,
        ItemSortBy.RANDOM,
    )

@StringRes
fun getStringRes(sort: ItemSortBy): Int =
    when (sort) {
        ItemSortBy.SORT_NAME,
        ItemSortBy.SERIES_SORT_NAME,
        -> R.string.sort_by_name

        ItemSortBy.PREMIERE_DATE -> R.string.sort_by_date_released

        ItemSortBy.DATE_CREATED -> R.string.sort_by_date_added

        ItemSortBy.DATE_LAST_CONTENT_ADDED -> R.string.sort_by_date_episode_added

        ItemSortBy.DATE_PLAYED,
        ItemSortBy.SERIES_DATE_PLAYED,
        -> R.string.sort_by_date_played

        ItemSortBy.RANDOM -> R.string.sort_by_random

        // Wholphin+: each rating by its name (the community rating is FilmAffinity's, the critics' is Rotten Tomatoes)
        ItemSortBy.COMMUNITY_RATING -> R.string.plus_sort_filmaffinity

        ItemSortBy.VIDEO_BIT_RATE -> R.string.plus_sort_imdb

        ItemSortBy.STUDIO -> R.string.plus_sort_country

        ItemSortBy.CRITIC_RATING -> R.string.plus_sort_rotten

        ItemSortBy.OFFICIAL_RATING -> R.string.official_rating

        ItemSortBy.PLAY_COUNT -> R.string.play_count

        ItemSortBy.AIRED_EPISODE_ORDER -> R.string.aired_episode_order

        ItemSortBy.RUNTIME -> R.string.runtime_sort

        ItemSortBy.DEFAULT -> R.string.default_track

        ItemSortBy.ALBUM -> R.string.album

        ItemSortBy.ALBUM_ARTIST -> R.string.album_artist

        ItemSortBy.ARTIST -> R.string.artist

        else -> throw IllegalArgumentException("Unsupported sort option: $sort")
    }

@Composable
fun rememberSortOptions(collectionType: CollectionType?): List<ItemSortBy> =
    remember(collectionType) {
        when (collectionType) {
            CollectionType.MOVIES -> MovieSortOptions
            CollectionType.TVSHOWS -> SeriesSortOptions
            CollectionType.MUSIC -> AlbumSortOptions
            CollectionType.BOXSETS -> BoxSetSortOptions
            else -> VideoSortOptions
        }
    }

@Composable
fun rememberSortOptions(type: BaseItemKind): List<ItemSortBy> =
    remember(type) {
        when (type) {
            BaseItemKind.MOVIE -> MovieSortOptions
            BaseItemKind.SERIES -> SeriesSortOptions
            BaseItemKind.SEASON -> SeriesSortOptions
            BaseItemKind.EPISODE -> EpisodeSortOptions
            BaseItemKind.AUDIO -> SongSortOptions
            BaseItemKind.MUSIC_ALBUM -> AlbumSortOptions
            BaseItemKind.MUSIC_ARTIST -> ArtistSortOptions
            BaseItemKind.BOX_SET -> BoxSetSortOptions
            else -> VideoSortOptions
        }
    }
