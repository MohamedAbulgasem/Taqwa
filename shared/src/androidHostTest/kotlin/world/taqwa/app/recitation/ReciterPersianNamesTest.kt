package world.taqwa.app.recitation

import world.taqwa.app.i18n.UiLanguage
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Every reciter of the bundled catalogue is named in Persian letters under Persian (the owner's
 * answer of 5 December 2026), and exactly as the manifest publishes it under Arabic and Urdu.
 */
class ReciterPersianNamesTest {
    private fun manifest(): RecitationManifest {
        val name = "commonMain/composeResources/files/recitation/manifest.json"
        val file = listOf(File("src/$name"), File("shared/src/$name")).first { it.isFile }
        return ManifestJson.parse(file.readText())
    }

    @Test
    fun `no bundled reciter keeps an Arabic yeh or kaf under Persian`() {
        val arabicOnly = setOf(Char(0x064A), Char(0x0649), Char(0x0643))
        val reciters = manifest().reciters
        assertEquals(10, reciters.size)
        var changed = 0
        for (reciter in reciters) {
            val persian = reciter.displayName(UiLanguage.PERSIAN)
            assertFalse(persian.any { it in arabicOnly }, persian)
            assertEquals(reciter.nameAr.length, persian.length, persian)
            assertEquals(reciter.nameAr, reciter.displayName(UiLanguage.ARABIC))
            assertEquals(reciter.nameAr, reciter.displayName(UiLanguage.URDU))
            if (persian != reciter.nameAr) changed++
        }
        // Nine of the ten carry a yeh or a kaf; Abdul Basit Abdus-Samad has neither.
        assertTrue(changed == 9, "changed $changed")
    }
}
