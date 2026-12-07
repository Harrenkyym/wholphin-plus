package com.github.damontecres.wholphin.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.data.model.HomeRowViewOptions
import com.github.damontecres.wholphin.ui.cards.BannerCard
import com.github.damontecres.wholphin.ui.cards.ItemRowTitle
import com.github.damontecres.wholphin.ui.playback.isPlayKeyUp
import com.github.damontecres.wholphin.ui.playback.playable
import com.github.damontecres.wholphin.ui.playback.scale
import kotlinx.coroutines.delay

/** Time each item stays on screen before the hero row moves to the next one. */
const val HERO_ROTATE_MILLIS = 8_000L

/**
 * A home row shown as a hero: one large card at a time that rotates through the row's items on
 * its own, with dots showing where it is. Left/right move by hand and restart the timer.
 *
 * Any home page source can ask for it with [HomeRowViewOptions.hero]. While the hero has focus it
 * reports the current item as the focused position, so the page header and backdrop follow it.
 */
@Composable
fun HeroRow(
    title: String,
    items: List<BaseItem?>,
    viewOptions: HomeRowViewOptions,
    initialIndex: Int,
    focusRequester: FocusRequester,
    onFocusIndex: (Int) -> Unit,
    onClickIndex: (Int, BaseItem) -> Unit,
    onLongClickIndex: (Int, BaseItem) -> Unit,
    onPlayIndex: (Int, BaseItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val count = items.size
    var index by remember(count) {
        mutableIntStateOf(initialIndex.coerceIn(0, (count - 1).coerceAtLeast(0)))
    }
    var focused by remember { mutableStateOf(false) }
    val currentOnFocusIndex by rememberUpdatedState(onFocusIndex)

    LaunchedEffect(index, count) {
        if (count > 1) {
            delay(HERO_ROTATE_MILLIS)
            index = (index + 1) % count
        }
    }
    LaunchedEffect(index, focused) {
        if (focused) currentOnFocusIndex(index)
    }

    val item = items.getOrNull(index)
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier,
    ) {
        ItemRowTitle(title)
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = viewOptions.spacing.dp),
        ) {
            BannerCard(
                name = item?.data?.seriesName ?: item?.name,
                item = item,
                aspectRatio = viewOptions.aspectRatio.ratio,
                imageType = viewOptions.imageType.imageType,
                imageContentScale = viewOptions.contentScale.scale,
                played = item?.data?.userData?.played ?: false,
                favorite = item?.favorite ?: false,
                playPercent = item?.data?.userData?.playedPercentage ?: 0.0,
                onClick = { item?.let { onClickIndex(index, it) } },
                onLongClick = { item?.let { onLongClickIndex(index, it) } },
                cardHeight = viewOptions.heightDp.dp,
                useSeriesForPrimary = viewOptions.useSeries,
                modifier =
                    Modifier
                        .focusRequester(focusRequester)
                        .onFocusChanged { focused = it.isFocused }
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown || count < 2) {
                                false
                            } else if (event.key == Key.DirectionRight) {
                                index = (index + 1) % count
                                true
                            } else if (event.key == Key.DirectionLeft && index > 0) {
                                // At the first item, left falls through (e.g. to open the nav drawer)
                                index -= 1
                                true
                            } else {
                                false
                            }
                        }.onKeyEvent { event ->
                            if (isPlayKeyUp(event) && item?.type?.playable == true) {
                                onPlayIndex(index, item)
                                true
                            } else {
                                false
                            }
                        },
            )
            if (count > 1) {
                HeroDots(count = count, current = index)
            }
        }
    }
}

@Composable
private fun HeroDots(
    count: Int,
    current: Int,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.padding(start = 4.dp),
    ) {
        repeat(count) { i ->
            Box(
                modifier =
                    Modifier
                        .size(if (i == current) 10.dp else 6.dp)
                        .clip(CircleShape)
                        .background(
                            if (i == current) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                            },
                        ),
            )
        }
    }
}
