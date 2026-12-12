package app.rei.core.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Rei's mark, as on the app icon: 零 (rei, zero) as a ring left open, with a note dropping
 * into the gap. The ring takes the icon's indigo on a light page and its lilac on a dark one.
 */
@Composable
fun ReiLogo(modifier: Modifier = Modifier, size: Dp = 32.dp) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val ring = if (dark) RING_ON_DARK else RING_ON_LIGHT
    Canvas(modifier.size(size).semantics { contentDescription = "Rei" }) {
        val s = this.size.minDimension
        val radius = s * 0.4f
        val stroke = s * 0.2f
        // Open from just past the top round to the right, where the note sits.
        drawArc(
            color = ring,
            startAngle = 0f,
            sweepAngle = 279f,
            useCenter = false,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = Size(radius * 2, radius * 2),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        drawCircle(NOTE, radius = s * 0.1f, center = Offset(s * 0.807f, s * 0.243f))
    }
}

private val RING_ON_LIGHT = Color(0xFF26215C)
private val RING_ON_DARK = Color(0xFFCECBF6)
private val NOTE = Color(0xFFF0997B)
