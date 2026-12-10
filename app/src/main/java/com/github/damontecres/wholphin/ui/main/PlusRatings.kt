package com.github.damontecres.wholphin.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.ui.components.rememberQuickDetailsContentMap
import java.util.Locale

/**
 * Wholphin+: each rating with its own icon before the number, FilmAffinity first:
 * [FA] 7,8 • [IMDb] 7,8 • [tomato] 93%. Plus the "SOLO VO" badge.
 */
private val FaBlue = Color(0xFF1C5FA8)
private val ImdbYellow = Color(0xFFF5C518)

@Composable
private fun Badge(
    text: String,
    background: Color,
    color: Color,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(3.dp))
                .background(background),
    ) {
        Text(text, color = color, fontWeight = FontWeight.ExtraBold, fontSize = 10.sp, lineHeight = 10.sp, maxLines = 1)
    }
}

/** The quick details icons (star, tomatoes) plus the FilmAffinity and IMDb badges */
@Composable
fun rememberPlusRatingsContentMap(style: TextStyle): Map<String, InlineTextContent> {
    val base = rememberQuickDetailsContentMap(style)
    return remember(base, style) {
        base +
            mapOf(
                "plus_fa" to
                    InlineTextContent(Placeholder(1.7.em, 1.15.em, PlaceholderVerticalAlign.TextCenter)) {
                        Badge("FA", FaBlue, Color.White)
                    },
                "plus_imdb" to
                    InlineTextContent(Placeholder(2.7.em, 1.15.em, PlaceholderVerticalAlign.TextCenter)) {
                        Badge("IMDb", ImdbYellow, Color.Black)
                    },
            )
    }
}

private const val SEP = "  •  "

private fun one(value: Double) = String.format(Locale("es", "ES"), "%.1f", value)

/** Appends " • [FA] 7,8 • [IMDb] 7,8 • [tomato] 93%" (only the ones there are) */
fun AnnotatedString.Builder.appendPlusRatings(
    fa: Double?,
    imdb: Float?,
    critic: Float?,
) {
    fa?.let {
        append(SEP)
        appendInlineContent("plus_fa", "FA")
        append(" " + one(it))
    }
    imdb?.let {
        append(SEP)
        appendInlineContent("plus_imdb", "IMDb")
        append(" " + one(it.toDouble()))
    }
    critic?.let {
        append(SEP)
        appendInlineContent(if (it >= 60f) "fresh" else "rotten", "RT")
        append(" ${it.toInt()}%")
    }
}

/** "SOLO VO": no Spanish audio and an original version that isn't Spanish */
@Composable
fun PlusOnlyOriginalBadge(modifier: Modifier = Modifier) {
    Box(
        modifier =
            modifier
                .clip(RoundedCornerShape(3.dp))
                .background(Color(0xFFB3261E))
                .padding(horizontal = 6.dp, vertical = 1.dp),
    ) {
        // The same size as the genres and themes line
        Text("SOLO VO", color = Color.White, fontWeight = FontWeight.Bold, style = androidx.tv.material3.MaterialTheme.typography.bodyMedium)
    }
}
