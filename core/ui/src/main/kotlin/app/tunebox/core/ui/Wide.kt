package app.tunebox.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration

/**
 * The window is wider than it is tall (a phone turned sideways): layouts stacked top to
 * bottom run out of height, so they go side by side instead.
 */
@Composable
fun isWide(): Boolean {
    val config = LocalConfiguration.current
    return config.screenWidthDp > config.screenHeightDp
}
