package world.taqwa.app.i18n

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NumberMarksTest {
    private val western = "0"
    private val arabicIndic = Char(0x0660).toString()
    private val extended = Char(0x06F0).toString()
    private val bengali = Char(0x09E6).toString()
    private val devanagari = Char(0x0966).toString()

    private val arabicDecimal = Char(0x066B)
    private val arabicThousands = Char(0x066C)
    private val narrowSpace = Char(0x202F)

    @Test
    fun `the Arabic marks are U+066B and U+066C`() {
        assertEquals(arabicDecimal, NumberMarks.ARABIC_DECIMAL_SEPARATOR)
        assertEquals(arabicThousands, NumberMarks.ARABIC_THOUSANDS_SEPARATOR)
        assertEquals(narrowSpace, NumberMarks.NARROW_NO_BREAK_SPACE)
    }

    /** The decimal mark, the thousands mark and an angle's point for [tag] drawn with [zero]. */
    private fun marks(tag: String, zero: String): Triple<Char, Char, Char> =
        Triple(NumberMarks.decimal(tag, zero), NumberMarks.thousands(tag, zero), NumberMarks.point(zero))

    @Test
    fun `the table by language and digits`() {
        val eastern = Triple(arabicDecimal, arabicThousands, arabicDecimal)
        val plain = Triple('.', ',', '.')
        // Persian: its phones draw the Extended Arabic-Indic digits; the watches draw Western ones.
        assertEquals(eastern, marks("fa", extended))
        assertEquals(eastern, marks("fa-IR", extended))
        assertEquals(eastern, marks("fa-AF", extended))
        assertEquals(plain, marks("fa-IR", western))
        // Arabic: the Arabic marks beside Arabic-Indic digits only.
        assertEquals(eastern, marks("ar-EG", arabicIndic))
        assertEquals(eastern, marks("ar-SA", arabicIndic))
        assertEquals(eastern, marks("ar", arabicIndic))
        assertEquals(plain, marks("ar", western))
        assertEquals(plain, marks("ar-LY", western))
        assertEquals(plain, marks("ar-SA", western))
        // Urdu: India's phones draw the extended set, Pakistan's Western digits.
        assertEquals(eastern, marks("ur-IN", extended))
        assertEquals(plain, marks("ur-PK", western))
        assertEquals(plain, marks("ur-IN", western))
        // Every other language as before.
        assertEquals(plain, marks("en", western))
        assertEquals(plain, marks("en-GB", western))
        assertEquals(plain, marks("bn-BD", bengali))
        assertEquals(plain, marks("bn", western))
        assertEquals(plain, marks("hi-IN", western))
        assertEquals(plain, marks("hi-IN", devanagari))
        assertEquals(plain, marks("ms-MY", western))
        assertEquals(Triple(',', narrowSpace, '.'), marks("fr-FR", western))
        assertEquals(Triple(',', '.', '.'), marks("tr-TR", western))
        assertEquals(Triple(',', '.', '.'), marks("id-ID", western))
        assertEquals(Triple(',', '.', '.'), marks("in-ID", western))
        assertEquals(plain, marks("", ""))
    }

    @Test
    fun `the digit set decides before the language does`() {
        // A Samsung phone in ar-LY set to Arabic-Indic digits, or any interface drawn in them.
        assertEquals(arabicDecimal, NumberMarks.decimal("ar-LY", arabicIndic))
        assertEquals(arabicThousands, NumberMarks.thousands("fr", arabicIndic))
        assertTrue(NumberMarks.easternDigits(Char(0x0660)))
        assertTrue(NumberMarks.easternDigits(Char(0x06F0)))
        assertFalse(NumberMarks.easternDigits('0'))
        assertFalse(NumberMarks.easternDigits(Char(0x09E6)))
    }

    @Test
    fun `a mark the platform writes around its zero changes nothing`() {
        // A left-to-right mark before the digit, as some formatters write around a number.
        assertEquals(arabicDecimal, NumberMarks.point(Char(0x200E).toString() + extended))
        assertEquals('.', NumberMarks.point(Char(0x200E).toString() + western))
    }
}
