package world.taqwa.app.design

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity

/**
 * A line limit for a text that must not be cut at larger text sizes: [atDefaultSize] while the
 * text is the default size (so the screen is drawn as it always was), and no limit once the
 * reader has made it larger, when a clipped name or caption cannot be read at all. The same test
 * as `TaqwaPrimaryButton`'s: a font scale above 1.
 */
@Composable
fun maxLinesAtDefaultSize(atDefaultSize: Int): Int =
    if (LocalDensity.current.fontScale > 1f) Int.MAX_VALUE else atDefaultSize
