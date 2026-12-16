package world.taqwa.app.feature.tasbeeh

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.i18n.createPlatformFormat
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.dhikr_meaning_subhanallah
import world.taqwa.app.tasbeeh.TasbeehPresets
import kotlin.test.Test

/**
 * What the Tasbeeh draws under a built-in phrase, by interface (DhikrBlock): under a Latin-script
 * interface its transliteration and its meaning in the interface's language; under Hindi its
 * meaning alone, never the Latin transliteration (the owner's answer of 5 December 2026); under an
 * Arabic-script or Bengali interface the phrase alone, as before.
 */
@OptIn(ExperimentalTestApi::class)
class DhikrMeaningTest {

    private val dhikr = TasbeehPresets.builtIn.first { it.id == "subhanallah" }.parts.single().dhikr

    private fun ComposeUiTest.block() {
        val format = createPlatformFormat()
        setContent {
            TaqwaThemeBody(dark = false) {
                CompositionLocalProvider(LocalPlatformFormat provides format) {
                    DhikrBlock(dhikr, custom = false)
                }
            }
        }
        waitForIdle()
    }

    private fun shows(tag: String, meaning: Boolean, transliteration: Boolean) = inLanguage(tag) {
        runComposeUiTest {
            block()
            val meaningText = runBlocking { getString(Res.string.dhikr_meaning_subhanallah) }
            onAllNodesWithText(dhikr.arabic, useUnmergedTree = true).assertCountEquals(1)
            onAllNodesWithText(meaningText, useUnmergedTree = true).assertCountEquals(if (meaning) 1 else 0)
            onAllNodesWithText(dhikr.transliteration!!, useUnmergedTree = true)
                .assertCountEquals(if (transliteration) 1 else 0)
        }
    }

    @Test
    fun hindiShowsTheMeaningAndNoTransliteration() = shows("hi", meaning = true, transliteration = false)

    @Test
    fun englishShowsTheTransliterationAndTheMeaning() = shows("en", meaning = true, transliteration = true)

    @Test
    fun malayShowsTheTransliterationAndTheMeaning() = shows("ms", meaning = true, transliteration = true)

    @Test
    fun persianShowsThePhraseAlone() = shows("fa", meaning = false, transliteration = false)

    @Test
    fun arabicShowsThePhraseAlone() = shows("ar", meaning = false, transliteration = false)

    @Test
    fun urduShowsThePhraseAlone() = shows("ur", meaning = false, transliteration = false)

    @Test
    fun bengaliShowsThePhraseAlone() = shows("bn", meaning = false, transliteration = false)
}
