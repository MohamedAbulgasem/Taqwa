package world.taqwa.app.i18n

/**
 * [arabic] in the letters Persian writes: the Arabic yeh (U+064A) and alef maqsura (U+0649) as the
 * Persian yeh (U+06CC), and the Arabic kaf (U+0643) as the Persian keheh (U+06A9). Every other
 * letter, the hamza forms and the article among them, stays as it is. For names written in Arabic
 * that a Persian interface shows, the reciters' first (the owner's answer of 5 December 2026):
 * Persian draws its yeh without the two dots at the end of a word, so the Arabic letters read as
 * foreign spelling there.
 */
fun persianLetters(arabic: String): String = buildString(arabic.length) {
    for (c in arabic) {
        append(
            when (c) {
                ARABIC_YEH, ALEF_MAQSURA -> PERSIAN_YEH
                ARABIC_KAF -> PERSIAN_KAF
                else -> c
            },
        )
    }
}

private val ARABIC_YEH = Char(0x064A)
private val ALEF_MAQSURA = Char(0x0649)
private val ARABIC_KAF = Char(0x0643)
private val PERSIAN_YEH = Char(0x06CC)
private val PERSIAN_KAF = Char(0x06A9)
