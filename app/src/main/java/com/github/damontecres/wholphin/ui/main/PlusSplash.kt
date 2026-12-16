package com.github.damontecres.wholphin.ui.main

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.github.damontecres.wholphin.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Wholphin+: the app opens on its logo with a spinner and only shows itself once the home page
 * has its rows, instead of showing every part loading. Keys are held back meanwhile.
 */
object PlusStartup {
    val ready = MutableStateFlow(false)

    /** The home page started loading (so we wait for its rows) */
    @Volatile var homeSeen = false

    /** No home page after this long (login, a link from the launcher...): show the app */
    const val NO_HOME_MILLIS = 15_000L

    /** Never hold the app longer than this */
    const val MAX_MILLIS = 45_000L

    fun homeLoaded() {
        ready.value = true
    }

    /** Different each time Android starts the app from scratch */
    private val process = java.util.UUID.randomUUID().toString()

    /** Changes each time the app is opened: the home page then starts on its hero again */
    val opened = MutableStateFlow(process)

    @Volatile private var leftAt = 0L

    /** Away this long counts as opening the app again (not a blink through another screen) */
    private const val AWAY_MILLIS = 30_000L

    fun left() {
        leftAt = android.os.SystemClock.elapsedRealtime()
    }

    /** Back on screen; [onHome]: with the home page in front (not a movie's page left open) */
    fun back(onHome: Boolean) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (onHome && leftAt > 0 && now - leftAt > AWAY_MILLIS) opened.value = "$process-$now"
    }
}

@Composable
fun PlusSplash() {
    val ready by PlusStartup.ready.collectAsState()
    LaunchedEffect(Unit) {
        delay(PlusStartup.NO_HOME_MILLIS)
        if (!PlusStartup.homeSeen) PlusStartup.ready.value = true
        delay(PlusStartup.MAX_MILLIS - PlusStartup.NO_HOME_MILLIS)
        PlusStartup.ready.value = true
    }
    AnimatedVisibility(
        visible = !ready,
        exit = fadeOut(tween(600)),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            // Dark, like the app's card on the launcher
            modifier = Modifier.fillMaxSize().background(Color(0xFF14161F)),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(56.dp),
            ) {
                // The banner art has a wide transparent margin: drawn bigger so the logo itself is big
                Image(
                    painter = painterResource(R.mipmap.ic_banner_foreground),
                    contentDescription = "Wholphin",
                    contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                    modifier =
                        Modifier
                            .width(560.dp)
                            .height(315.dp)
                            .graphicsLayer(scaleX = 1.7f, scaleY = 1.7f),
                )
                LoadingDots()
            }
        }
    }
}

/** Three dots; one grows at a time, slowly, in a loop (calmer than a spinning circle) */
@Composable
private fun LoadingDots() {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "dots")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec =
            androidx.compose.animation.core.infiniteRepeatable(
                animation = tween(durationMillis = 2700, easing = androidx.compose.animation.core.LinearEasing),
            ),
        label = "phase",
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(22.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(28.dp),
    ) {
        repeat(3) { i ->
            // 0..1 while this dot's turn lasts, smooth up and down
            val local = (phase - i).let { if (it < 0f || it >= 1f) 0f else it }
            val grow = kotlin.math.sin(local * Math.PI).toFloat()
            Box(
                modifier =
                    Modifier
                        .size((12 + 12 * grow).dp)
                        .background(Color.White.copy(alpha = 0.45f + 0.5f * grow), androidx.compose.foundation.shape.CircleShape),
            )
        }
    }
}
