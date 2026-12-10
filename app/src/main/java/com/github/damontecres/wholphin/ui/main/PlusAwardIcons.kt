package com.github.damontecres.wholphin.ui.main

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val GoldLight = Color(0xFFFFE08A)
private val Gold = Color(0xFFE2B33C)
private val GoldDark = Color(0xFF9C7419)

/**
 * Wholphin+: the award of a season, drawn (no image to download): a Golden Globe, a gold globe
 * with its meridians on a stepped pedestal. Shown before the award rows' titles and big in the hero.
 */
@Composable
fun GoldenGlobeIcon(
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size * 0.72f, size)) {
        val w = this.size.width
        val h = this.size.height
        val r = w * 0.36f
        val c = Offset(w / 2, r + h * 0.02f)
        // Globe
        drawCircle(
            brush = Brush.radialGradient(listOf(GoldLight, Gold, GoldDark), center = Offset(c.x - r * 0.35f, c.y - r * 0.35f), radius = r * 1.5f),
            radius = r,
            center = c,
        )
        val line = Stroke(width = w * 0.022f)
        // Meridians and parallels
        drawOval(GoldDark.copy(alpha = 0.7f), topLeft = Offset(c.x - r * 0.45f, c.y - r), size = Size(r * 0.9f, r * 2), style = line)
        drawLine(GoldDark.copy(alpha = 0.7f), Offset(c.x, c.y - r), Offset(c.x, c.y + r), strokeWidth = line.width)
        drawLine(GoldDark.copy(alpha = 0.7f), Offset(c.x - r, c.y), Offset(c.x + r, c.y), strokeWidth = line.width)
        drawOval(GoldDark.copy(alpha = 0.5f), topLeft = Offset(c.x - r * 0.9f, c.y - r * 0.55f), size = Size(r * 1.8f, r * 0.3f), style = line)
        drawOval(GoldDark.copy(alpha = 0.5f), topLeft = Offset(c.x - r * 0.9f, c.y + r * 0.25f), size = Size(r * 1.8f, r * 0.3f), style = line)
        // Stem and stepped pedestal
        val top = c.y + r
        drawRect(Brush.verticalGradient(listOf(Gold, GoldDark)), topLeft = Offset(c.x - w * 0.06f, top), size = Size(w * 0.12f, h * 0.12f))
        val p = Path().apply {
            moveTo(c.x - w * 0.24f, top + h * 0.12f)
            lineTo(c.x + w * 0.24f, top + h * 0.12f)
            lineTo(c.x + w * 0.34f, h * 0.96f)
            lineTo(c.x - w * 0.34f, h * 0.96f)
            close()
        }
        drawPath(p, Brush.verticalGradient(listOf(GoldLight, Gold, GoldDark), startY = top, endY = h))
        drawRect(GoldDark, topLeft = Offset(c.x - w * 0.4f, h * 0.95f), size = Size(w * 0.8f, h * 0.05f))
    }
}

/** The icon for a row or slide title, if it is about a big award season ("…Globos de Oro…") */
@Composable
fun AwardIconFor(
    text: String?,
    size: Dp,
    modifier: Modifier = Modifier,
): Boolean {
    val t = text.orEmpty().lowercase()
    return when {
        "globos de oro" in t || "globo de oro" in t -> {
            GoldenGlobeIcon(size, modifier)
            true
        }

        else -> false
    }
}
