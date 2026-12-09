package app.tunebox.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.tunebox.core.model.MiniPlayerStyle

/** The three mini player styles side by side, each a small drawing of the bottom of the screen. */
@Composable
internal fun MiniPlayerStylePicker(selected: MiniPlayerStyle, onSelect: (MiniPlayerStyle) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MiniPlayerStyle.entries.forEach { style ->
                val isSelected = style == selected
                val outline = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(style) }),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.8f)
                            .clip(RoundedCornerShape(14.dp))
                            .border(if (isSelected) 2.dp else 1.dp, outline, RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .padding(8.dp),
                    ) {
                        PageLines(Modifier.align(Alignment.TopCenter))
                        StylePreview(style, Modifier.align(Alignment.BottomCenter))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = isSelected, onClick = null, modifier = Modifier.padding(4.dp).size(20.dp))
                        Text(style.label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                }
            }
        }
        Text(
            selected.description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            // Two lines for every style, so switching doesn't move the page.
            minLines = 2,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )
    }
}

/** Faint rows standing for the page behind the bars. */
@Composable
private fun PageLines(modifier: Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        repeat(3) { i ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(faint()))
                Spacer(Modifier.width(5.dp))
                Box(Modifier.height(5.dp).fillMaxWidth(if (i == 1) 0.55f else 0.75f).clip(CircleShape).background(faint()))
            }
        }
    }
}

@Composable
private fun StylePreview(style: MiniPlayerStyle, modifier: Modifier) {
    val bar = MaterialTheme.colorScheme.surfaceContainerHighest
    when (style) {
        MiniPlayerStyle.PILLS -> Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            SongRow(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(bar))
            Spacer(Modifier.height(4.dp))
            Tabs(Modifier.clip(CircleShape).background(bar).padding(horizontal = 6.dp), gap = 9.dp)
        }
        MiniPlayerStyle.CARD -> Column(
            modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(bar),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            SongRow(Modifier.fillMaxWidth())
            Box(Modifier.fillMaxWidth().padding(horizontal = 6.dp).height(1.dp).background(faint()))
            Tabs(Modifier.fillMaxWidth(), gap = 0.dp, spread = true)
        }
        MiniPlayerStyle.BUBBLE -> Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            Tabs(Modifier.clip(CircleShape).background(bar).padding(horizontal = 5.dp), gap = 7.dp)
            Spacer(Modifier.width(4.dp))
            Box(
                Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(bar)
                    .border(1.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                    .padding(3.dp)
                    .clip(CircleShape)
                    .background(cover()),
            )
        }
    }
}

/** A cover, two lines of text and a play sign. */
@Composable
private fun SongRow(modifier: Modifier) {
    Row(modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(11.dp).clip(RoundedCornerShape(2.dp)).background(cover()))
        Spacer(Modifier.width(4.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Box(Modifier.height(3.dp).fillMaxWidth(0.8f).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)))
            Box(Modifier.height(3.dp).fillMaxWidth(0.5f).clip(CircleShape).background(faint()))
        }
        Box(Modifier.size(5.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface))
    }
}

/** Three tab icons, the first one selected. */
@Composable
private fun Tabs(modifier: Modifier, gap: Dp, spread: Boolean = false) {
    Row(
        modifier.height(14.dp),
        horizontalArrangement = if (spread) Arrangement.SpaceEvenly else Arrangement.spacedBy(gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(3) { i ->
            val color = MaterialTheme.colorScheme.onSurface.let { if (i == 0) it else it.copy(alpha = 0.4f) }
            Box(Modifier.size(5.dp).clip(CircleShape).background(color))
        }
    }
}

@Composable
private fun faint() = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)

@Composable
private fun cover(): Color = MaterialTheme.colorScheme.tertiary
