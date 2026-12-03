package world.taqwa.app.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import world.taqwa.app.widget.isIosPlatform

/**
 * The face the Widgets screen's picture of a widget draws in: the face that widget really has on
 * this phone (spec rules 7 to 9).
 *
 * [widgetDrawsAppFont] is true where the real widget draws the app's own face, which is the
 * iPhone's (home-screen, Lock Screen and Ayah widgets all draw Manrope), and false for the Android
 * prayer-times widget, which keeps the system font because a launcher-side `TextView` cannot load
 * an app's font resources and Glance can only name system families. [latinFamily] is the face the
 * interface gives its Latin script: `null` in Arabic, Urdu and Bengali, which have none to give, so
 * those pictures stay as they were.
 */
fun widgetPictureFamily(widgetDrawsAppFont: Boolean, latinFamily: FontFamily?): FontFamily? =
    // face: the system face is exactly what the Android prayer widget draws (spec rule 9).
    if (widgetDrawsAppFont) latinFamily else FontFamily.Default

/**
 * [style], a `TaqwaText` one (so its family is the interface's own, or none outside Latin script),
 * drawn in [widgetPictureFamily]'s face. A style with no family, as Arabic, Urdu and Bengali
 * interfaces have, is returned as it is: the platform's own face already draws it as the widget
 * does.
 */
fun widgetPictureStyle(style: TextStyle, widgetDrawsAppFont: Boolean): TextStyle =
    if (style.fontFamily == null) style else style.copy(fontFamily = widgetPictureFamily(widgetDrawsAppFont, style.fontFamily))

/**
 * [style] as the home-screen or Lock Screen widget it pictures draws it on this phone. The prayer
 * widget draws the app's font on the iPhone and the system font on Android; only that platform
 * seam decides, as it does for the copy the Widgets screen shows beside the picture.
 */
@Composable
internal fun widgetPictured(style: TextStyle): TextStyle = widgetPictureStyle(style, widgetDrawsAppFont = isIosPlatform)
