package world.taqwa.app.i18n

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LineSeparatorTest {
    private val western = "0"
    private val arabicIndic = Char(0x0660).toString()
    private val extended = Char(0x06F0).toString()
    private val bengali = Char(0x09E6).toString()

    private val dot = " " + Char(0x00B7) + " "
    private val bar = Char(0x00A0) + "| "

    @Test
    fun `the two marks are the dot between spaces and the bar held to the part before it`() {
        assertEquals(dot, LineSeparator.DOT)
        assertEquals(bar, LineSeparator.BAR)
    }

    @Test
    fun `the table by language and digits`() {
        // Persian: always the bar, with its own digits and with the Western digits the watches draw.
        assertEquals(bar, LineSeparator.of("fa", extended))
        assertEquals(bar, LineSeparator.of("fa-IR", extended))
        assertEquals(bar, LineSeparator.of("fa-AF", extended))
        assertEquals(bar, LineSeparator.of("fa-IR", western))
        // Arabic: the bar beside Arabic-Indic digits only.
        assertEquals(dot, LineSeparator.of("ar", western))
        assertEquals(dot, LineSeparator.of("ar-LY", western))
        assertEquals(bar, LineSeparator.of("ar", arabicIndic))
        assertEquals(bar, LineSeparator.of("ar-EG", arabicIndic))
        assertEquals(bar, LineSeparator.of("ar-SA", arabicIndic))
        // Urdu: Pakistan's phones draw Western digits and India's the extended set.
        assertEquals(dot, LineSeparator.of("ur-PK", western))
        assertEquals(bar, LineSeparator.of("ur-IN", extended))
        assertEquals(bar, LineSeparator.of("ur", arabicIndic))
        // Every other language keeps the dot, whatever digits its phone draws.
        assertEquals(dot, LineSeparator.of("en", western))
        assertEquals(dot, LineSeparator.of("en-US", arabicIndic))
        assertEquals(dot, LineSeparator.of("bn-BD", bengali))
        assertEquals(dot, LineSeparator.of("ms-MY", western))
        assertEquals(dot, LineSeparator.of("hi-IN", western))
        assertEquals(dot, LineSeparator.of("fr", western))
        assertEquals(dot, LineSeparator.of("tr", western))
        assertEquals(dot, LineSeparator.of("id", western))
        assertEquals(dot, LineSeparator.of("", ""))
    }

    @Test
    fun `a bidi mark before the platform's zero changes nothing`() {
        val rlm = Char(0x200F).toString()
        val alm = Char(0x061C).toString()
        val lrm = Char(0x200E).toString()
        assertEquals(bar, LineSeparator.of("ar", rlm + arabicIndic))
        assertEquals(bar, LineSeparator.of("ur-IN", alm + extended))
        assertEquals(dot, LineSeparator.of("ar", lrm + western))
        assertEquals(Char(0x06F0), LineSeparator.zeroOf(rlm + extended))
        assertEquals('0', LineSeparator.zeroOf(rlm))
        assertEquals('0', LineSeparator.zeroOf(""))
    }

    @Test
    fun `apply leaves a line alone where the dot stays`() {
        val line = "Juz 3" + dot + "Page 42"
        assertEquals(line, LineSeparator.apply(line, LineSeparator.of("en", western)))
        val arabic = arabicJuzPage(western)
        assertEquals(arabic, LineSeparator.apply(arabic, LineSeparator.of("ar-LY", western)))
    }

    @Test
    fun `apply writes the bar into a Persian line and an Egyptian one`() {
        val persian = persianJuzPage()
        val shown = LineSeparator.apply(persian, LineSeparator.of("fa-IR", extended))
        assertFalse(Char(0x00B7) in shown)
        assertEquals(persian.replace(dot, bar), shown)
        assertTrue(shown.contains(Char(0x00A0) + "|"))

        val egyptian = arabicJuzPage(arabicIndic) + dot + "x"
        val egyptianShown = LineSeparator.apply(egyptian, LineSeparator.of("ar-EG", arabicIndic))
        assertEquals(2, egyptianShown.count { it == '|' })
        assertFalse(Char(0x00B7) in egyptianShown)
    }

    @Test
    fun `a wrapped line never starts with the bar`() {
        // The only breakable space is the one after the bar: the one before it is a no-break space.
        val shown = LineSeparator.apply(persianJuzPage(), LineSeparator.BAR)
        val barAt = shown.indexOf('|')
        assertEquals(Char(0x00A0), shown[barAt - 1])
        assertEquals(' ', shown[barAt + 1])
    }

    private fun letters(vararg codes: Int): String = codes.joinToString("") { Char(it).toString() }

    /** Juz 3 and page 42 in Persian: the words joined to their numbers as values-fa writes them. */
    private fun persianJuzPage(): String {
        val juz = letters(0x062C, 0x0632, 0x0621)
        val page = letters(0x0635, 0x0641, 0x062D, 0x0647, 0x0654)
        val three = Char(0x06F3).toString()
        val fortyTwo = Char(0x06F4).toString() + Char(0x06F2)
        return juz + Char(0x00A0) + three + dot + page + Char(0x00A0) + fortyTwo
    }

    /** Juz 3 and page 42 in Arabic, in the digits whose zero is [zero]. */
    private fun arabicJuzPage(zero: String): String {
        fun digit(d: Int) = (zero[0] + d).toString()
        val juz = letters(0x0627, 0x0644, 0x062C, 0x0632, 0x0621)
        val page = letters(0x0635, 0x0641, 0x062D, 0x0629)
        return juz + " " + digit(3) + dot + page + " " + digit(4) + digit(2)
    }
}
