package com.github.damontecres.wholphin.ui.main

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.ui.components.CircularProgress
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
    const val NO_HOME_MILLIS = 4_000L

    /** Never hold the app longer than this */
    const val MAX_MILLIS = 45_000L

    fun homeLoaded() {
        ready.value = true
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
        exit = fadeOut(tween(400)),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxSize().background(Color(0xFF1B1E2E)),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(32.dp),
            ) {
                Image(
                    painter = painterResource(R.mipmap.ic_banner_foreground),
                    contentDescription = "Wholphin",
                    modifier = Modifier.width(420.dp),
                )
                CircularProgress(Modifier.size(40.dp))
            }
        }
    }
}
