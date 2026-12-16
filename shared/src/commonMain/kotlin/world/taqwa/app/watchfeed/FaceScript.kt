package world.taqwa.app.watchfeed

import world.taqwa.app.i18n.UiLanguage

/**
 * The language the feed writes the Galaxy watch face's words in, the words the face draws from its
 * slots: the prayers' names (Jumuʿah's too), the countdown's phrases, the Gregorian and Hijri dates
 * (with the spoken forms that travel beside them) and the day markers. Each interface language
 * writes its own, all ten today: [IN_ENGLISH] is empty. A language put in it would have its face
 * words written in English, as a phone outside the ten's are (the Lead's call 3), and in Western
 * digits ([WatchDigits]); the feed is one for every watch, so the Wear OS app, its Tile and the
 * Apple Watch would show those words in English too.
 *
 * The face draws in the fonts it bundles, Manrope and its Noto Sans Arabic subset, and a Bengali
 * or Devanagari run in the watch's own Noto Sans Bengali UI or Noto Sans Devanagari UI, which its
 * fit tools measure in pinned copies (`tools/watchface/get-system-fonts.sh`). A word in any other
 * script would be drawn in the watch's fallback font at widths no tool has measured, and on the
 * Moon's curves with glyphs the runtime may place apart from their letters (Ruling 37): the face
 * gate (`scripts/face-gate.sh`) refuses such a form, and `scripts/release.sh` runs that gate on
 * every release, the phone's alone too. This list is the way to keep such a script off the face
 * until it is measured.
 *
 * Hindi was here from build 7 until its Devanagari was measured; since the owner's call of
 * 7 December 2026 for 1.9.0 a Hindi phone sends the face, and both watches, its own words. Persian,
 * whose letters and zero-width non-joiner the face's Arabic subset holds, and Malay, in Latin
 * letters, write their own words too, and the fit tools measure every one of them.
 * `tools/watchface/hijri-fit.py` and `moon-fit.py` read this list, and fail on a language that is
 * neither in it nor drawn by a rule of theirs.
 *
 * The rest of the feed stays in the interface language, since the watches draw it in their system
 * fonts and the face never draws it: the screen reader's words, the screens' words, the face
 * screen's phrases and the "next prayer in" heading. A language put here would need those to
 * follow its face words into English, the spoken lines and the city too, or Today would set an
 * English name inside a heading in the interface language, as build 7's Hindi did.
 */
internal object FaceScript {

    /** The interface languages whose face words the feed writes in English: none today. */
    val IN_ENGLISH: Set<UiLanguage> = emptySet()

    /** The language [language]'s face words are written in: itself, or English for one in [IN_ENGLISH]. */
    fun wordsLanguage(language: UiLanguage): UiLanguage =
        if (language in IN_ENGLISH) UiLanguage.ENGLISH else language
}
