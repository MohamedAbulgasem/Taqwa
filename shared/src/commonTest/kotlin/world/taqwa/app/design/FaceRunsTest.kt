package world.taqwa.app.design

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A text is cut into faces where the iPhone widgets cut it (TaqwaWidgetFont.runs): letters Manrope
 * lacks are the system face's, letters it has are Manrope's, and spaces, digits and punctuation go
 * with the run they stand in.
 */
class FaceRunsTest {

    /** The runs as (text, manrope) pairs, which read more plainly than offsets. */
    private fun runs(text: String) = faceRuns(text).map { text.substring(it.start, it.end) to it.manrope }

    @Test
    fun aLatinTextIsOneManropeRun() {
        assertEquals(listOf("Subhan Allah, 33 times." to true), runs("Subhan Allah, 33 times."))
        assertEquals(listOf("İkindi vaktine" to true), runs("İkindi vaktine"))
    }

    @Test
    fun anArabicTextIsOneSystemRunSpacesAndStopIncluded() {
        assertEquals(listOf("سبحان الله." to false), runs("سبحان الله."))
        assertEquals(listOf("القاهرة" to false), runs("القاهرة"))
    }

    @Test
    fun aBilingualNameIsCutAfterTheSeparator() {
        assertEquals(listOf("Fajr · " to true, "الفجر" to false), runs("Fajr · الفجر"))
        assertEquals(listOf("Astaghfirullah " to true, "أستغفر الله" to false), runs("Astaghfirullah أستغفر الله"))
        assertEquals(listOf("then Isha · " to true, "العشاء" to false), runs("then Isha · العشاء"))
    }

    @Test
    fun punctuationAfterAnArabicRunStaysWithIt() {
        assertEquals(
            listOf("No city matches “" to true, "طرابلس”." to false),
            runs("No city matches “طرابلس”."),
        )
    }

    @Test
    fun leadingNeutralsJoinTheFirstRun() {
        assertEquals(listOf("“الرحمن " to false, "now" to true), runs("“الرحمن now"))
        assertEquals(listOf("12 Rahman" to true), runs("12 Rahman"))
    }

    @Test
    fun aTextWithNoLetterIsManrope() {
        assertEquals(listOf("33" to true), runs("33"))
        assertEquals(emptyList(), runs(""))
    }

    /** A mark belongs to the letter it sits on: Arabic harakat with their letters, and a Latin letter
     * whose combining accent Manrope lacks goes to the system face whole, accent and all. */
    @Test
    fun marksStayWithTheirLetter() {
        assertEquals(listOf("سُبْحَانَ" to false), runs("سُبْحَانَ"))
        assertEquals(listOf("Jumu" to true, "ʿ" to false, "ah" to true), runs("Jumuʿah"))
        assertEquals(listOf("caf" to true, "é" to false), runs("café"))
    }

    @Test
    fun aLetterOutsideTheBmpIsOneCharacter() {
        assertEquals(listOf("A " to true, "😀" to false), runs("A 😀"))
    }

    @Test
    fun onlyTheRunsManropeLacksGetTheSystemFace() {
        val text = "Fajr · الفجر"
        val styled = systemFaceWhereManropeLacks(text)
        assertEquals(text, styled.text)
        assertEquals(1, styled.spanStyles.size)
        val span = styled.spanStyles.single()
        assertEquals(FontFamily.Default, span.item.fontFamily)
        assertEquals("الفجر", text.substring(span.start, span.end))
        assertTrue(systemFaceWhereManropeLacks("Maghrib in").spanStyles.isEmpty())
    }

    /**
     * A Quran search hit's Urdu snippet, its matched word already lit: the system face is laid over
     * the Urdu and the highlight stays where it was.
     */
    @Test
    fun aHighlightedTextKeepsItsHighlightUnderTheSystemFace() {
        val lit = SpanStyle(fontWeight = FontWeight.SemiBold)
        val hit = buildAnnotatedString {
            append("آپ کہہ دیجئے کہ وه ")
            withStyle(lit) { append("اللہ") }
            append(" تعالیٰ ایک (ہی) ہے")
        }
        val styled = systemFaceWhereManropeLacks(hit)
        assertEquals(hit.text, styled.text)
        val highlight = styled.spanStyles.single { it.item == lit }
        assertEquals("اللہ", hit.text.substring(highlight.start, highlight.end))
        val face = styled.spanStyles.single { it.item.fontFamily == FontFamily.Default }
        assertEquals(0 to hit.text.length, face.start to face.end)
        val latin = buildAnnotatedString { withStyle(lit) { append("Allah") }; append(" is One") }
        assertEquals(latin, systemFaceWhereManropeLacks(latin))
    }
}
