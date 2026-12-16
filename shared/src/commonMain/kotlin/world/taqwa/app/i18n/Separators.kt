package world.taqwa.app.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/**
 * The separator a line this format writes takes ([LineSeparator]): from the format's language and
 * its own digit zero. For the callers with no composition: notifications, downloads, the lock
 * screen's second line.
 */
fun PlatformFormat.lineSeparator(): String = LineSeparator.of(languageTag(), localizedDigits(0))

/**
 * The separator the screen draws ([LineSeparator]): the interface language as the strings resolve
 * it (`ui_language`), and the digits the screen's numbers are drawn in ([LocalPlatformFormat]).
 */
@Composable
fun lineSeparator(): String {
    val language = uiLanguage()
    val format = LocalPlatformFormat.current
    return remember(language, format) { LineSeparator.of(language, LineSeparator.zeroOf(format.localizedDigits(0))) }
}

/**
 * [text], a string resource or a line built from parts with the dot between them, as the screen
 * draws it: each dot written as [lineSeparator]. Every other language and digit set gets [text]
 * back unchanged.
 */
@Composable
fun separated(text: String): String = LineSeparator.apply(text, lineSeparator())
