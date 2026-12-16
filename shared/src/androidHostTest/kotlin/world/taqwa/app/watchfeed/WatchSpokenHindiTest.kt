package world.taqwa.app.watchfeed

import world.taqwa.app.i18n.UiLanguage
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A Hindi phone's feed speaks and shows the phone's own Hindi strings (`values-hi/strings.xml`),
 * read as `watchSpoken()` and `watchScreenWords()` read them in a Hindi environment: since the
 * owner's call for 1.9.0 the feed no longer carries English words under Hindi. The golden
 * `phone-capetown-hi12` holds the same words in a whole feed.
 */
class WatchSpokenHindiTest {

    @Test
    fun theHindiSpokenWordsAreThePhonesHindiStrings() {
        val spoken = BundledSpoken.of(UiLanguage.HINDI)
        assertEquals("%1\$s में %2\$s बाक़ी, %3\$s पर", spoken.countdown)
        assertEquals("%1\$s में एक मिनट से कम बाक़ी, %2\$s पर", spoken.countdownSoon)
    }

    @Test
    fun theHindiScreensWordsAreThePhonesHindiStrings() {
        val screens = BundledScreenStrings.words(UiLanguage.HINDI)
        assertEquals("आज", screens.today)
        assertEquals("तक़वा", screens.appName)
        assertEquals("अपने फ़ोन पर तक़वा खोलें", screens.openOnPhone)
    }
}
