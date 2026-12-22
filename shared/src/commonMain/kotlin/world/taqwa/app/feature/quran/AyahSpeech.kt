package world.taqwa.app.feature.quran

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.withStyle
import world.taqwa.app.quran.PassageTranslation
import world.taqwa.app.quran.TextKind
import world.taqwa.app.recitation.SpeechText

/**
 * What a screen reader gets for an ayah (accessibility round 1, design §5): its number, then the
 * translation in its own language — and never the Arabic. The Quran is recited by one of the
 * app's reciters or not at all; a phone voice reading Uthmani text is not a recitation, so the
 * Arabic is hidden from semantics wherever it is drawn and the card offers Play instead.
 *
 * The same holds for the Quran's words inside the translation: Tafsir al-Muyassar quotes the ayah
 * it explains, and every translation writes the disjoined letters at the 30 ayahs that open with
 * them. So the translation is spoken as [SpeechText.withoutQuranText] leaves it ([translationKind]
 * and [surah]:[ayah] say which rule applies), and an ayah with nothing else in it speaks its number
 * alone. [ayah] is the place the text belongs to: the card's own ayah, or the first of a run of
 * ayahs that share the text ([firstAyahSharing]). What the card shows is unchanged.
 *
 * The translation's run is tagged with [translationLanguage] so that a voice for that language can
 * read it. On iOS, CMP maps the tag to `UIAccessibilitySpeechAttributeLanguage`, which VoiceOver
 * honours. On Android, Compose passes it on as a `LocaleSpan` in the node's text (ui-text-android
 * 1.12.1, `AndroidAccessibilitySpannableString`). Whether TalkBack then switches voice is something
 * to observe on a device; this code cannot promise it.
 */
internal fun spokenAyah(
    ayahLabel: String,
    translation: String?,
    translationLanguage: String,
    translationKind: TextKind,
    surah: Int,
    ayah: Int,
): AnnotatedString {
    val spoken = spokenTranslation(translation, translationLanguage, translationKind, surah, ayah)
    return buildAnnotatedString {
        append(ayahLabel)
        if (spoken != null) {
            append(". ")
            append(spoken)
        }
    }
}

/**
 * The translation's part of [spokenAyah] on its own, for a place that says which ayah it is beside
 * it: a search result. Null when the text holds nothing but the Quran's own words.
 */
internal fun spokenTranslation(
    translation: String?,
    translationLanguage: String,
    translationKind: TextKind,
    surah: Int,
    ayah: Int,
): AnnotatedString? = translation
    ?.let { SpeechText.withoutQuranText(translationKind, translationLanguage, surah, ayah, it) }
    ?.takeIf { it.isNotBlank() }
    ?.let { spokenIn(translationLanguage, it) }

/**
 * The translation of [ayahs] of [surah] as one text, for a page that shows a passage whole: each
 * ayah's as its card speaks it, joined as [PassageTranslation] joins them on the page. [texts] is
 * the whole surah's, which tells an ayah that shares its text with the ones before it. Null when
 * nothing is left to say.
 */
internal fun spokenPassage(
    texts: Map<Int, String>,
    ayahs: Iterable<Int>,
    translationLanguage: String,
    translationKind: TextKind,
    surah: Int,
): AnnotatedString? {
    val spoken = ayahs.mapNotNull { ayah ->
        spokenTranslation(texts[ayah], translationLanguage, translationKind, surah, firstAyahSharing(texts, ayah))
            ?.let { ayah to it.text }
    }
    return PassageTranslation.join(spoken.toMap())?.let { spokenIn(translationLanguage, it) }
}

/** [text] tagged with [language], for a voice that speaks it. */
private fun spokenIn(language: String, text: String): AnnotatedString =
    buildAnnotatedString { withStyle(SpanStyle(localeList = LocaleList(language))) { append(text) } }

/**
 * The first of the consecutive ayahs in [texts] that carry [ayah]'s text: [ayah] itself unless the
 * ayah before it carries the same. Diyanet and Muyassar give one text to a run of up to fourteen
 * ayahs and store it under each, so Diyanet's Hud 11:2 and 11:3 show 11:1's text again, its
 * opening letters with it. Which Quran words a text carries depends on the place it belongs to,
 * so the card speaks a run's text by the run's first ayah, as read-aloud reads it
 * ([SpeechText.prepare]).
 */
internal fun firstAyahSharing(texts: Map<Int, String>, ayah: Int): Int {
    val text = texts[ayah] ?: return ayah
    var first = ayah
    while (texts[first - 1] == text) first--
    return first
}
