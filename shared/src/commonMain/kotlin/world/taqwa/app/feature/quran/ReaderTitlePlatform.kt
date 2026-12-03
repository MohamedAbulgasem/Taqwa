package world.taqwa.app.feature.quran

/**
 * Whether the Bengali interface's Latin title in the reader's header keeps one line above the default
 * size where its line breaker may end no line between its words, stepping down to the size the default
 * size draws it at where nothing larger fits (OB1's choice 2, [latinTitleFit]). Android: yes. Its
 * breaker (Minikin) ends no line after a hyphen while hyphenation is off, Compose's default, so on the
 * header's two lines every name but "Ali 'Imran" broke inside its word where it did not fit one line,
 * and a Mushaf page turn into and out of Al-Mumtahanah's pages moved the page on a 360 dp phone. iPhone:
 * no. Its breaker ends a line after a hyphen ("Al-" over "Mumtahanah"), and the iPhone is drawn as it
 * was (the owner's call B1 of 1.8.0): on a 320 dp iPhone the names with no break even there
 * (Al-'Ankabut, Al-'Adiyat and Muhammad) keep round 2's two lines, broken inside the word.
 */
internal expect val titlesStepDownOnOneLine: Boolean
