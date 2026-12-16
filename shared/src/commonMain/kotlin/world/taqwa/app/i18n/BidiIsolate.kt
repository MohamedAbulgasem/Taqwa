package world.taqwa.app.i18n

import world.taqwa.app.widget.isIosPlatform

/**
 * A run of one direction kept whole inside a sentence of the other (spec §2.4): [text] between a
 * first-strong isolate and its pop (U+2068 … U+2069). "Umm al-Qura" inside an Arabic sentence,
 * «أم القرى» inside an English one.
 */
fun isolated(text: String): String = "\u2068$text\u2069"

/**
 * A clock time spliced into a sentence. A 12-hour time ("5:10 PM", "٥:١٠ م", "ÖS 5:10") is digits,
 * a space and a marker, often in another script from the sentence around it. Left bare, the bidi
 * algorithm lets the words beside it reorder those pieces: in Urdu, whose marker is Latin, "6:32 PM"
 * comes out "PM 6:32". Wrapped by [isolated], it stays one unit whichever way the sentence runs.
 *
 * Only a time that is more than digits and a colon is wrapped. A 24-hour time has always been
 * spliced bare and reads correctly in every language the app speaks, so long as the word before it
 * runs the sentence's own way: set right after an Arabic word inside a left-to-right sentence it
 * takes that word's direction, which is why a notification isolates a paired prayer name it
 * splices. The time itself comes back exactly as it was given: under the default setting every sentence that splices a time is byte for byte what
 * it was before this helper. The notifications, the adhkar caption, the timetable and Match my
 * mosque lines and About these times splice through here; the Prayer screen's sub-lines, which
 * isolated every time from the start, keep [isolated] itself.
 */
fun isolatedClock(clockTime: String): String =
    if (clockTime.all { it.isDigit() || it == ':' }) clockTime else isolated(clockTime)

/**
 * [text] with each of its spaces a no-break space (U+00A0), so a line never ends inside it: a date
 * ("5 Disember 2026") kept whole beside the words before it, which wrap ahead of it instead.
 */
fun unbroken(text: String): String = text.replace(' ', '\u00A0')

/**
 * [text] with the space after its first [part] a no-break one, so the word after [part] (a number's
 * unit, "6,558 km") never wraps away from it; [text] as it was where [part] is not followed by a space.
 */
fun joinedToNext(text: String, part: String): String {
    val at = text.indexOf("$part ")
    if (part.isEmpty() || at < 0) return text
    val space = at + part.length
    return text.substring(0, space) + '\u00A0' + text.substring(space + 1)
}

/**
 * [clockTime] for a line that draws the time and nothing else (a Prayer row's time, the time under
 * the countdown, a widget picture's). Under Urdu on an ur-IN phone a 12-hour time is Extended
 * Arabic-Indic digits and the Latin AM or PM, with no right-to-left letter. Compose on Android
 * measures a line's width with Android's first-strong rule (`Layout.getDesiredWidth`), which meets
 * the Latin marker first and measures the time left to right as one run, but draws it in the
 * interface's right-to-left direction, as three runs that come out wider: the line broke inside the
 * marker and drew "P" with "M" under it, or "P" alone where one line was allowed. A right-to-left
 * mark before it makes the measure take the direction the line is drawn in, and draws nothing, so
 * the time reads whole, its marker on the left, in the order ur-PK's Western-digit times have always
 * had on these lines.
 *
 * Every other time comes back exactly as it was given: a 24-hour one, one in Western or Bengali
 * digits, one whose marker is a right-to-left word (Arabic's م, Persian's), and every time on the
 * iPhone, whose text was never seen to break so. A sentence that splices a time keeps
 * [isolatedClock]: its first strong letter is the sentence's own, and it measured right.
 */
fun clockLine(clockTime: String): String =
    if (!isIosPlatform && measuresLeftToRight(clockTime)) "$RIGHT_TO_LEFT_MARK$clockTime" else clockTime

/**
 * Whether [clockTime] is Arabic-script digits beside Latin letters with no right-to-left letter:
 * the one shape whose first strong letter (Latin) is not the direction an Urdu line draws it in.
 */
internal fun measuresLeftToRight(clockTime: String): Boolean =
    clockTime.any(::isArabicScriptDigit) &&
        clockTime.any { it in 'A'..'Z' || it in 'a'..'z' } &&
        clockTime.none { isRightToLeftLetter(it) && !isArabicScriptDigit(it) }

private fun isArabicScriptDigit(c: Char): Boolean = c in '\u0660'..'\u0669' || c in '\u06F0'..'\u06F9'

/** Hebrew's and Arabic's blocks and their presentation forms: the letters, and their marks with them. */
private fun isRightToLeftLetter(c: Char): Boolean =
    c in '\u0590'..'\u08FF' || c in '\uFB1D'..'\uFDFF' || c in '\uFE70'..'\uFEFF'

/** U+200F, a right-to-left mark: a strong right-to-left character that draws nothing. */
internal const val RIGHT_TO_LEFT_MARK: String = "\u200F"
