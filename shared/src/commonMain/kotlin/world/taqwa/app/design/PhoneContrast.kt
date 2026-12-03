package world.taqwa.app.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State

/**
 * Whether the phone itself asks for more contrast, kept current while the app runs (accessibility
 * round 2, spec §4): iOS Increase Contrast; on Android the High contrast level (Android 14+; not
 * Medium, the owner's answer of 26 November) or high-contrast text (Android 16+). Older Android
 * phones always answer false. [TaqwaTheme] reads it and chooses the palette with [taqwaColors].
 */
@Composable
expect fun rememberPhoneHighContrast(): State<Boolean>
