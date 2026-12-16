package world.taqwa.app.feature.quran

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import world.taqwa.app.quran.TranslationSearchFold

/**
 * [text] with every place the translation search matched [query] wearing [style] (spec 2b §2.1:
 * the matched substring in the primary colour and semibold, the rest secondary). The places are the
 * search's own, found by [TranslationSearchFold.matchedRanges] in the terms of the translation's
 * language [languageCode]: case as that language lowers it, and the letters and marks the search
 * folds, so a Hindi कुरआन lights the written क़ुरआन and a Persian محمد the written محمّد, each with
 * every mark it carries. What is highlighted is exactly what was matched; while the snippet was
 * scanned for the query as typed, a hit the fold found showed no lit words at all.
 *
 * Pure and free of Compose's runtime — no `@Composable`, no colours of its own — so the rule is
 * unit-tested in `commonTest` rather than on a device. Occurrences never overlap: the scan resumes
 * after each match. An empty or blank [query] returns the text unstyled, which is what a search
 * field mid-clear hands us.
 */
internal fun highlightMatches(text: String, query: String, languageCode: String, style: SpanStyle): AnnotatedString {
    val ranges = TranslationSearchFold.matchedRanges(languageCode, text, query)
    if (ranges.isEmpty()) return AnnotatedString(text)
    // The text's own spelling, not the query's: the ayah is quoted as it is written.
    return buildAnnotatedString {
        append(text)
        ranges.forEach { addStyle(style, it.first, it.last + 1) }
    }
}
