package world.taqwa.app.design

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import world.taqwa.app.i18n.isLatinScriptUi

/**
 * The characters Manrope maps, as first-last pairs: its own `cmap`, read from the files with
 * fontTools (the five weights map the same 678). ManropeCoverageTest holds the table against the
 * font files, so a new Manrope that maps more fails the suite rather than drawing in the wrong face.
 */
private val ManropeCoverage = intArrayOf(
    0x000D, 0x000D, 0x0020, 0x007E, 0x00A0, 0x0113, 0x0116, 0x012B, 0x012E, 0x0131, 0x0134, 0x0137,
    0x0139, 0x013E, 0x0141, 0x0148, 0x014A, 0x014D, 0x0150, 0x017E, 0x0192, 0x0192, 0x01A0, 0x01A1,
    0x01AF, 0x01B0, 0x0218, 0x021B, 0x0259, 0x0259, 0x02C6, 0x02C7, 0x02D8, 0x02DD, 0x0374, 0x0375,
    0x037E, 0x037E, 0x0384, 0x038A, 0x038C, 0x038C, 0x038E, 0x03A1, 0x03A3, 0x03CE, 0x0400, 0x045F,
    0x0490, 0x0491, 0x04AE, 0x04AF, 0x04BA, 0x04BB, 0x04E8, 0x04E9, 0x1E80, 0x1E85, 0x1E9E, 0x1E9E,
    0x1EA0, 0x1EF9, 0x2011, 0x2011, 0x2013, 0x2014, 0x2018, 0x201A, 0x201C, 0x2022, 0x2026, 0x2026,
    0x2030, 0x2030, 0x2039, 0x203A, 0x2044, 0x2044, 0x2060, 0x2060, 0x2070, 0x2070, 0x2074, 0x2079,
    0x2080, 0x2089, 0x20A3, 0x20A3, 0x20A9, 0x20AC, 0x20AE, 0x20AE, 0x20B1, 0x20B1, 0x20B4, 0x20B4,
    0x20B9, 0x20BA, 0x20BD, 0x20BD, 0x20BF, 0x20BF, 0x2116, 0x2116, 0x2122, 0x2122, 0x2190, 0x2193,
    0x21B5, 0x21B5, 0x2202, 0x2202, 0x2205, 0x2205, 0x220F, 0x220F, 0x2211, 0x2212, 0x2215, 0x2215,
    0x221A, 0x221A, 0x221E, 0x221E, 0x222B, 0x222B, 0x2248, 0x2248, 0x2260, 0x2260, 0x2264, 0x2265,
    0x25CA, 0x25CA, 0xE001, 0xE003, 0xE007, 0xE009, 0xFB01, 0xFB02,
)

/** Whether Manrope draws [codePoint] itself. */
internal fun manropeMaps(codePoint: Int): Boolean {
    var low = 0
    var high = ManropeCoverage.size / 2 - 1
    while (low <= high) {
        val mid = (low + high) ushr 1
        when {
            codePoint < ManropeCoverage[2 * mid] -> high = mid - 1
            codePoint > ManropeCoverage[2 * mid + 1] -> low = mid + 1
            else -> return true
        }
    }
    return false
}

/** One stretch of a text, [start] to [end] (exclusive, in UTF-16 units), drawn in one face. */
internal data class FaceRun(val start: Int, val end: Int, val manrope: Boolean)

/**
 * [text] cut where it changes face, by the iPhone widgets' rule (`TaqwaWidgetFont.runs` in
 * TaqwaWidgetFont.swift), so the app and the widgets cut a text in the same places. A character,
 * with the marks and joiners that belong to it, is the system face's when Manrope lacks any part of
 * it, and Manrope's when it is a letter or mark Manrope has; anything else Manrope has (a space, a
 * digit, punctuation) belongs to the run before it, or, at the start, to the first run after it. So
 * an Arabic phrase keeps its own spaces and its full stop, and "Fajr · الفجر" is "Fajr · " and
 * "الفجر". A text with no letter at all is one Manrope run.
 */
internal fun faceRuns(text: String): List<FaceRun> {
    val runs = mutableListOf<FaceRun>()
    var leadingFrom = -1
    var i = 0
    while (i < text.length) {
        val start = i
        var covered = true
        var lettered = false
        var joinNext = false
        // One character: a code point, then the marks, joiners and variation selectors that hang
        // on it, and whatever a zero-width joiner joins to it.
        do {
            val cp = codePointAt(text, i)
            i += if (cp > 0xFFFF) 2 else 1
            if (!manropeMaps(cp)) covered = false
            if (isLetterOrMark(cp)) lettered = true
            joinNext = cp == ZeroWidthJoiner
        } while (i < text.length && (joinNext || hangsOnPrevious(codePointAt(text, i))))
        val manrope: Boolean? = when {
            !covered -> false
            lettered -> true
            else -> null
        }
        if (manrope == null) {
            if (runs.isEmpty()) {
                if (leadingFrom < 0) leadingFrom = start
            } else {
                runs[runs.lastIndex] = runs.last().copy(end = i)
            }
            continue
        }
        val last = runs.lastOrNull()
        if (last != null && last.manrope == manrope) {
            runs[runs.lastIndex] = last.copy(end = i)
        } else {
            runs += FaceRun(if (runs.isEmpty() && leadingFrom >= 0) leadingFrom else start, i, manrope)
        }
    }
    if (runs.isEmpty() && text.isNotEmpty()) runs += FaceRun(0, text.length, true)
    return runs
}

private const val ZeroWidthJoiner = 0x200D

private fun codePointAt(text: String, index: Int): Int {
    val high = text[index]
    if (high.isHighSurrogate() && index + 1 < text.length && text[index + 1].isLowSurrogate()) {
        return 0x10000 + ((high.code - 0xD800) shl 10) + (text[index + 1].code - 0xDC00)
    }
    return high.code
}

private fun isMark(cp: Int): Boolean = cp <= 0xFFFF && Char(cp).category.let {
    it == CharCategory.NON_SPACING_MARK || it == CharCategory.COMBINING_SPACING_MARK || it == CharCategory.ENCLOSING_MARK
}

/** A letter (Swift's `CharacterSet.letters`: letters and marks). A code point past the BMP counts as one. */
private fun isLetterOrMark(cp: Int): Boolean = cp > 0xFFFF || Char(cp).isLetter() || isMark(cp)

/** Part of the character before it: a combining mark, a joiner or a variation selector. */
private fun hangsOnPrevious(cp: Int): Boolean =
    isMark(cp) || cp == 0x200C || cp == ZeroWidthJoiner || cp in 0xFE00..0xFE0F

/**
 * [text] with each run Manrope lacks ([faceRuns]) set in the system face. Pure, so a test can hold
 * it; [TaqwaText.mixed] is what screens use.
 */
internal fun systemFaceWhereManropeLacks(text: String): AnnotatedString =
    systemFaceWhereManropeLacks(AnnotatedString(text))

/**
 * [text], which already carries styles of its own (a search hit's highlighted words), with the
 * system face laid over each run Manrope lacks, as [systemFaceWhereManropeLacks] does for a plain
 * text: the styles it had stay, and only the family changes.
 */
internal fun systemFaceWhereManropeLacks(text: AnnotatedString): AnnotatedString {
    val runs = faceRuns(text.text)
    if (runs.all { it.manrope }) return text
    return buildAnnotatedString {
        append(text)
        for (run in runs) {
            // face: the system face, for the letters Manrope lacks (spec rules 3 and 4).
            if (!run.manrope) addStyle(SpanStyle(fontFamily = FontFamily.Default), run.start, run.end)
        }
    }
}

/**
 * [text], which may mix scripts (a phrase of the reader's own, an Arabic search, "Fajr · الفجر"),
 * for a `Text` in the interface's face: under a Latin-script interface each run of letters Manrope
 * lacks draws in the system face, exactly as the whole text did in 1.7.0, and the rest in Manrope.
 *
 * Without it the platform fills in what Manrope lacks itself, and the two do not agree: Android
 * falls back to the system font, but the iPhone's CoreText falls back from a custom font to its
 * default cascade, whose Arabic is not SF Arabic (a lighter face, the name of God drawn another
 * way). The iPhone widgets found the same and cut their texts into runs (TaqwaWidgetFont.swift);
 * this is the app's side of it. Under Arabic, Urdu and Bengali the text is returned as it is: the
 * system face already draws all of it (spec rule 2).
 */
@Composable
fun TaqwaText.mixed(text: String): AnnotatedString =
    if (isLatinScriptUi()) systemFaceWhereManropeLacks(text) else AnnotatedString(text)

/** [mixed] for a text that carries styles of its own (a search hit's highlight), which it keeps. */
@Composable
fun TaqwaText.mixed(text: AnnotatedString): AnnotatedString =
    if (isLatinScriptUi()) systemFaceWhereManropeLacks(text) else text

/**
 * A text that may be in any script whatever the interface's (a Quran translation or tafsir the
 * reader picked, its name, its translator), drawn in [style]: under a Latin-script interface each
 * run of letters Manrope lacks draws in the system face, as [mixed] does, so an Urdu, Arabic or
 * Bengali translation under English draws exactly as 1.7.0 drew it, and not in the face the
 * iPhone's CoreText would fill in from a custom font (spec rule 3). A text with no such letter, and
 * every text under Arabic, Urdu and Bengali, is drawn as a plain `Text(String)`, as before.
 */
@Composable
fun MixedScriptText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    lineHeight: TextUnit = TextUnit.Unspecified,
    textAlign: TextAlign? = null,
    overflow: TextOverflow = TextOverflow.Clip,
    maxLines: Int = Int.MAX_VALUE,
) {
    val runs = if (isLatinScriptUi()) systemFaceWhereManropeLacks(text).takeIf { it.spanStyles.isNotEmpty() } else null
    if (runs == null) {
        Text(text, modifier = modifier, color = color, lineHeight = lineHeight, textAlign = textAlign, overflow = overflow, maxLines = maxLines, style = style)
    } else {
        Text(runs, modifier = modifier, color = color, lineHeight = lineHeight, textAlign = textAlign, overflow = overflow, maxLines = maxLines, style = style)
    }
}

/**
 * The same for what the reader types into a field ([mixed]): a field's `visualTransformation`
 * under a Latin-script interface, nothing under Arabic, Urdu and Bengali. It only sets faces, so
 * every offset maps to itself.
 */
@Composable
fun TaqwaText.mixedTyping(): VisualTransformation =
    if (isLatinScriptUi()) MixedScriptTyping else VisualTransformation.None

private object MixedScriptTyping : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText =
        TransformedText(systemFaceWhereManropeLacks(text.text), OffsetMapping.Identity)
}
