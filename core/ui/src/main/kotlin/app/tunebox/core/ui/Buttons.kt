package app.tunebox.core.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape

/*
 * Material's buttons and chips, dipping a little while pressed like the rest of the app.
 * Material draws their ripple itself, so the theme's press effect (PressDip) doesn't reach
 * them; these add the dip through their touch source. Same names as Material's and the
 * parameters the app uses, so a screen just imports these instead.
 */

@Composable
fun IconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: IconButtonColors = IconButtonDefaults.iconButtonColors(),
    content: @Composable () -> Unit,
) {
    val touch = remember { MutableInteractionSource() }
    androidx.compose.material3.IconButton(
        onClick = onClick,
        modifier = modifier.pressScale(touch, ICON_DIP),
        enabled = enabled,
        colors = colors,
        interactionSource = touch,
        content = content,
    )
}

@Composable
fun FilledIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = IconButtonDefaults.filledShape,
    content: @Composable () -> Unit,
) {
    val touch = remember { MutableInteractionSource() }
    androidx.compose.material3.FilledIconButton(
        onClick = onClick,
        modifier = modifier.pressScale(touch, BIG_DIP),
        shape = shape,
        interactionSource = touch,
        content = content,
    )
}

@Composable
fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val touch = remember { MutableInteractionSource() }
    androidx.compose.material3.Button(
        onClick = onClick,
        modifier = modifier.pressScale(touch, BUTTON_DIP),
        enabled = enabled,
        interactionSource = touch,
        content = content,
    )
}

@Composable
fun OutlinedButton(onClick: () -> Unit, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val touch = remember { MutableInteractionSource() }
    androidx.compose.material3.OutlinedButton(
        onClick = onClick,
        modifier = Modifier.pressScale(touch, BUTTON_DIP),
        enabled = enabled,
        interactionSource = touch,
        content = content,
    )
}

@Composable
fun TextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.textButtonColors(),
    content: @Composable RowScope.() -> Unit,
) {
    val touch = remember { MutableInteractionSource() }
    androidx.compose.material3.TextButton(
        onClick = onClick,
        modifier = modifier.pressScale(touch, BUTTON_DIP),
        enabled = enabled,
        colors = colors,
        interactionSource = touch,
        content = content,
    )
}

@Composable
fun FilterChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, enabled: Boolean = true) {
    val touch = remember { MutableInteractionSource() }
    androidx.compose.material3.FilterChip(
        selected = selected,
        onClick = onClick,
        label = label,
        modifier = Modifier.pressScale(touch, BUTTON_DIP),
        enabled = enabled,
        interactionSource = touch,
    )
}

/**
 * Small round icons dip the most; wide buttons a little, so they don't look like they're
 * falling away. Gentle all round: these are tapped all day, and a heavy press feels slow.
 */
private const val ICON_DIP = 0.9f
private const val BIG_DIP = 0.94f
private const val BUTTON_DIP = 0.97f
