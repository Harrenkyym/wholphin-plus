package com.github.damontecres.wholphin.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.data.model.HeroSlide
import com.github.damontecres.wholphin.data.model.HomeRowViewOptions
import com.github.damontecres.wholphin.ui.components.QuickDetails
import com.github.damontecres.wholphin.ui.components.TitleOrLogo
import com.github.damontecres.wholphin.ui.playback.isPlayKeyUp
import com.github.damontecres.wholphin.ui.playback.playable
import kotlinx.coroutines.delay

/** Time each item stays on screen before the hero moves to the next one (same as the web). */
const val HERO_ROTATE_MILLIS = 10_000L

/** Height of the hero. The page header is hidden while the hero has focus. */
val HERO_HEIGHT = 430.dp

/** No scrolling for focus moves inside the hero (it already sits at the top of the page) */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
object HeroNoScrollSpec : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(
        offset: Float,
        size: Float,
        containerSize: Float,
    ): Float = 0f
}

private val Gold = Color(0xFFF5C518)
private val Accent = Color(0xFF0B7FAB)

private fun key(id: Any?): String = id.toString().replace("-", "").lowercase()

/**
 * A home row shown as a hero, like a streaming platform's home page: the page backdrop shows the
 * current item and, on the left, its label («Especial Navidad»), logo, details, awards line, a hook
 * phrase, the whole overview, and Play / More info buttons. It rotates on its own; left on Play goes
 * to the previous item and right on More info to the next one.
 *
 * Any home page source can ask for it with [HomeRowViewOptions.hero]. The extra texts come from
 * [HomeRowViewOptions.heroSlides] (optional: without them it shows the item's own data). While the
 * hero has focus it reports the current item as the focused position, so the backdrop follows it.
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
    onFocusEnter: () -> Unit = {},
) {
    val count = items.size
    var index by remember(count) {
        mutableIntStateOf(initialIndex.coerceIn(0, (count - 1).coerceAtLeast(0)))
    }
    var focused by remember { mutableStateOf(false) }
    val currentOnFocusIndex by rememberUpdatedState(onFocusIndex)
    val slides = remember(viewOptions.heroSlides) { viewOptions.heroSlides.associateBy { key(it.id) } }

    LaunchedEffect(index, count) {
        if (count > 1) {
            delay(HERO_ROTATE_MILLIS)
            index = (index + 1) % count
        }
    }
    LaunchedEffect(index, focused) {
        if (focused) currentOnFocusIndex(index)
    }
    // Coming back up from the rows: show the whole hero again, not just its buttons
    val currentOnFocusEnter by rememberUpdatedState(onFocusEnter)
    LaunchedEffect(focused) {
        if (focused) currentOnFocusEnter()
    }

    val item = items.getOrNull(index)
    val leftArrow = remember { FocusRequester() }
    val rightArrow = remember { FocusRequester() }
    Box(modifier = modifier.height(HERO_HEIGHT).onFocusChanged { focused = it.hasFocus }) {
    if (count > 1) {
        // A discreet arrow on each side. Pressing up from the buttons lands on them; OK (or left/right
        // on them) changes the slide. The buttons themselves never change it.
        HeroArrow(
            left = true,
            heroFocused = focused,
            onStep = { index = (index - 1 + count) % count },
            modifier =
                Modifier
                    .align(Alignment.CenterStart)
                    .focusRequester(leftArrow)
                    .focusProperties {
                        right = rightArrow
                        down = focusRequester
                    },
        )
        HeroArrow(
            left = false,
            heroFocused = focused,
            onStep = { index = (index + 1) % count },
            modifier =
                Modifier
                    .align(Alignment.CenterEnd)
                    .focusRequester(rightArrow)
                    .focusProperties {
                        left = leftArrow
                        down = focusRequester
                    },
        )
    }
    Column(
        verticalArrangement = Arrangement.Bottom,
        modifier =
            Modifier
                .fillMaxSize()
                .padding(start = 48.dp, end = 48.dp, bottom = 8.dp),
    ) {
        // No cross-fade of the texts: on low-end TVs composing two slides at once stutters; the page
        // backdrop already fades between items.
        Box(contentAlignment = Alignment.BottomStart, modifier = Modifier.weight(1f)) {
            HeroInfo(item = item, slide = item?.let { slides[key(it.id)] }, fallbackLabel = title)
        }
        Spacer(Modifier.height(12.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val resume = (item?.data?.userData?.playbackPositionTicks ?: 0L) > 0L
            Button(
                onClick = {
                    item?.let { if (it.type.playable) onPlayIndex(index, it) else onClickIndex(index, it) }
                },
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                modifier =
                    Modifier
                        .focusRequester(focusRequester)
                        .focusProperties { if (count > 1) up = leftArrow }
                        .onKeyEvent { e -> playKey(e, item, index, onPlayIndex) },
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(if (resume) "Continuar" else "Reproducir")
            }
            Button(
                onClick = { item?.let { onClickIndex(index, it) } },
                onLongClick = { item?.let { onLongClickIndex(index, it) } },
                colors = ButtonDefaults.colors(containerColor = Color.White.copy(alpha = 0.18f)),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                modifier =
                    Modifier
                        .focusProperties { if (count > 1) up = rightArrow }
                        .onKeyEvent { e -> playKey(e, item, index, onPlayIndex) },
            ) {
                Icon(Icons.Default.Info, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Más info")
            }
        }
    }
    }
}

@OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)
@Composable
private fun HeroArrow(
    left: Boolean,
    heroFocused: Boolean,
    onStep: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    androidx.tv.material3.Surface(
        onClick = onStep,
        shape = androidx.tv.material3.ClickableSurfaceDefaults.shape(androidx.compose.foundation.shape.CircleShape),
        colors =
            androidx.tv.material3.ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                focusedContainerColor = Color.White.copy(alpha = 0.9f),
            ),
        scale = androidx.tv.material3.ClickableSurfaceDefaults.scale(focusedScale = 1.1f),
        modifier =
            modifier
                .padding(horizontal = 4.dp)
                .size(44.dp)
                .onFocusChanged { focused = it.isFocused }
                .onPreviewKeyEvent { e ->
                    // On an arrow, its own direction keeps changing the slide
                    val own = if (left) Key.DirectionLeft else Key.DirectionRight
                    if (e.key == own) {
                        if (e.type == KeyEventType.KeyDown) onStep()
                        true
                    } else {
                        false
                    }
                },
    ) {
        Icon(
            if (left) Icons.AutoMirrored.Filled.KeyboardArrowLeft else Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = if (left) "Anterior" else "Siguiente",
            tint = if (focused) Color.Black else Color.White.copy(alpha = if (heroFocused) 0.6f else 0.25f),
            modifier = Modifier.fillMaxSize().padding(4.dp),
        )
    }
}

private fun playKey(
    event: KeyEvent,
    item: BaseItem?,
    index: Int,
    onPlayIndex: (Int, BaseItem) -> Unit,
): Boolean =
    if (isPlayKeyUp(event) && item?.type?.playable == true) {
        onPlayIndex(index, item)
        true
    } else {
        false
    }

@Composable
private fun HeroInfo(
    item: BaseItem?,
    slide: HeroSlide?,
    fallbackLabel: String,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.Bottom),
        modifier = Modifier.fillMaxWidth(0.58f),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HeroLabel(slide?.label ?: fallbackLabel, memoriam = slide?.reason == "homenaje")
            slide?.extraLabels?.forEach { HeroLabel(it, memoriam = false) }
            slide?.source?.let {
                Text(it, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
        }
        TitleOrLogo(item = item, showLogo = true, modifier = Modifier.fillMaxWidth(0.8f))
        HeroDetailsLine(item, slide)
        val genresThemes =
            listOf(slide?.genres.orEmpty().joinToString(" · "), slide?.themes.orEmpty().joinToString(" · "))
                .filter { it.isNotBlank() }
                .joinToString("  |  ")
        if (genresThemes.isNotBlank()) {
            Text(genresThemes, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
        }
        slide?.highlight?.let {
            Text("🏆 $it", style = MaterialTheme.typography.titleSmall, color = Gold, fontWeight = FontWeight.Bold)
        }
        slide?.phrase?.takeIf { it.isNotBlank() }?.let {
            Text(
                it,
                style = MaterialTheme.typography.titleMedium,
                fontStyle = FontStyle.Italic,
                fontWeight = FontWeight.SemiBold,
            )
        }
        item?.data?.overview?.takeIf { it.isNotBlank() }?.let {
            // The whole overview, never cut: smaller text when it is long.
            Text(
                it,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = if (it.length > 380) 11.sp else 12.sp),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
            )
        }
        val crew =
            listOfNotNull(
                slide?.directors?.takeIf { it.isNotEmpty() }?.let { "Dirección: " + it.joinToString(" · ") },
                slide?.cast?.takeIf { it.isNotEmpty() }?.let { "Reparto: " + it.joinToString(" · ") },
            )
        if (crew.isNotEmpty()) {
            Text(
                crew.joinToString("     "),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

/** "1976 • 🇺🇸 Estados Unidos • 2h • ES-18 • FA 7,8 • 7,8★ • 93%🍅": the countries right after the year */
@Composable
private fun HeroDetailsLine(
    item: BaseItem?,
    slide: HeroSlide?,
) {
    val details = item?.ui?.quickDetails
    val style = MaterialTheme.typography.titleSmall
    val inline = com.github.damontecres.wholphin.ui.components.rememberQuickDetailsContentMap(style)
    val dot = "  \u2022  "
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (details != null) {
            val basic = details.basic
            val cut = basic.text.indexOf(dot)
            val countries = slide?.countries.orEmpty()
            val text =
                androidx.compose.ui.text.buildAnnotatedString {
                    if (cut > 0 && countries.isNotEmpty()) {
                        append(basic.subSequence(0, cut))
                        append(dot)
                        append(countries.joinToString(" · "))
                        append(basic.subSequence(cut, basic.length))
                    } else {
                        append(basic)
                        if (countries.isNotEmpty()) {
                            append(dot)
                            append(countries.joinToString(" · "))
                        }
                    }
                    details.officialRating?.let { append(it) }
                    slide?.faRating?.let {
                        append(dot)
                        pushStyle(androidx.compose.ui.text.SpanStyle(color = Gold, fontWeight = FontWeight.Bold))
                        append("FA")
                        pop()
                        append(" " + "%.1f".format(it).replace('.', ','))
                    }
                    details.communityRating?.let { append(it) }
                    details.criticRating?.let { append(it) }
                }
            Text(text, style = style, inlineContent = inline, maxLines = 1)
        }
        item?.timeRemainingOrRuntime?.let {
            com.github.damontecres.wholphin.ui.components.TimeRemaining(it, textStyle = style)
        }
    }
}

@Composable
private fun HeroLabel(
    text: String,
    memoriam: Boolean,
) {
    val shape = RoundedCornerShape(4.dp)
    val fondo =
        if (memoriam) {
            Modifier
                .background(Color.Black.copy(alpha = 0.55f))
                .border(1.dp, Color.White.copy(alpha = 0.7f), shape)
        } else {
            Modifier.background(Accent)
        }
    Box(
        modifier =
            Modifier
                .clip(shape)
                .then(fondo)
                .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
            color = Color.White,
        )
    }
}
