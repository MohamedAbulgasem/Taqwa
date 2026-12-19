package world.taqwa.app.i18n

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation

/**
 * What a number field keeps of what is typed: up to [max] digits, each folded to ASCII whatever
 * the keyboard's script (Western, Arabic-Indic, Persian, Bengali, Devanagari), and nothing else.
 */
internal fun foldDigits(typed: String, max: Int): String = buildString {
    for (c in typed) {
        val digit = when (c) {
            in '0'..'9' -> c
            in '٠'..'٩' -> '0' + (c - '٠')
            in '۰'..'۹' -> '0' + (c - '۰')
            in '০'..'৯' -> '0' + (c - '০')
            in '०'..'९' -> '0' + (c - '०')
            else -> null
        }
        if (digit != null && length < max) append(digit)
    }
}

/**
 * [raw]'s ASCII digits drawn in [format]'s own digits, one character for one. A digit the platform
 * writes in more than one character stays ASCII, so the offsets of the field never move.
 */
internal fun localDigitsShown(raw: String, format: PlatformFormat): String = buildString {
    for (c in raw) append(if (c in '0'..'9') format.localizedDigits(c - '0').singleOrNull() ?: c else c)
}

/** A field that keeps ASCII digits and draws the interface's own. Offsets map to themselves. */
internal class LocalDigitsTransformation(private val format: PlatformFormat) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText =
        TransformedText(AnnotatedString(localDigitsShown(text.text, format)), OffsetMapping.Identity)
}
