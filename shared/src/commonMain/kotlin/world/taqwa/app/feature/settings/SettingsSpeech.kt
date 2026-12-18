package world.taqwa.app.feature.settings

import world.taqwa.app.i18n.LineSeparator

/**
 * What one settings stop says for the texts it stands for (accessibility round 2, spec §5): a
 * downloaded surah's "36, Ya-Sin, 6.1 MB", an adjustment's "+5 min, 5:17", each as drawn. Joined
 * by the comma of the interface's script, "، " under Arabic and Urdu ([rtl]), as the prayer rows,
 * the player bar's place and a search hit's reference are; a part that is not there (an
 * adjustment's time, without a location) is left out.
 */
internal fun spokenParts(vararg parts: String?, rtl: Boolean): String =
    parts.filterNotNull().joinToString(spokenComma(rtl))

/**
 * A line drawn with the dot between its parts, "−2 min · paused (set for Diyanet)", as one stop
 * says it: each dot the comma [spokenParts] joins with, so the dot is not read out (accessibility
 * round 3, item 8.3c).
 */
internal fun spokenLine(line: String, rtl: Boolean): String = LineSeparator.apply(line, spokenComma(rtl))

/** The comma of the interface's script: the Arabic comma in a right-to-left one ([rtl]), else the Latin one. */
private fun spokenComma(rtl: Boolean): String = if (rtl) "${Char(0x060C)} " else ", "
