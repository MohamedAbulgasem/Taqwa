package world.taqwa.app.i18n

import androidx.compose.ui.text.AnnotatedString
import world.taqwa.app.feature.settings.BoardTimeTransformation
import kotlin.test.Test
import kotlin.test.assertEquals

/** Numbers typed into a field are kept as ASCII and shown in the interface's own digits (WP44). */
class LocalDigitsTest {
    private class Digits(private val set: String) : PlatformFormat {
        override fun languageTag() = "x"
        override fun localizedDigits(number: Int) = number.toString().map { set[it - '0'] }.joinToString("")
        override fun clockTime(hour: Int, minute: Int) = "$hour:$minute"
    }

    private val arabicIndic = Digits("٠١٢٣٤٥٦٧٨٩")
    private val western = Digits("0123456789")

    @Test
    fun aBoardTimeIsShownInTheInterfacesDigits() {
        val shown = BoardTimeTransformation(arabicIndic).filter(AnnotatedString("514")).text.text
        assertEquals("٥:١٤", shown)
    }

    @Test
    fun aBoardTimeInWesternDigitsIsUnchanged() {
        assertEquals("5:14", BoardTimeTransformation(western).filter(AnnotatedString("514")).text.text)
        assertEquals("20:27", BoardTimeTransformation(western).filter(AnnotatedString("2027")).text.text)
    }

    @Test
    fun aShortBoardTimeStillGetsTheInterfacesDigits() {
        assertEquals("٥١", BoardTimeTransformation(arabicIndic).filter(AnnotatedString("51")).text.text)
    }

    @Test
    fun theBoardTimeOffsetsStillMapOneForOne() {
        val t = BoardTimeTransformation(arabicIndic).filter(AnnotatedString("514"))
        assertEquals(1, t.offsetMapping.originalToTransformed(1))
        assertEquals(4, t.offsetMapping.originalToTransformed(3))
        assertEquals(1, t.offsetMapping.transformedToOriginal(1))
        assertEquals(3, t.offsetMapping.transformedToOriginal(4))
    }

    @Test
    fun aTypedArabicIndicTargetIsKeptAsAsciiAndShownAsArabicIndic() {
        val typed = "١٠٠"
        assertEquals("100", foldDigits(typed, 4))
        val shown = LocalDigitsTransformation(arabicIndic).filter(AnnotatedString("100")).text.text
        assertEquals("١٠٠", shown)
    }

    @Test
    fun aTargetKeepsFourDigitsAndDropsEverythingElse() {
        assertEquals("1000", foldDigits("10x00-5", 4))
        assertEquals("", foldDigits("abc", 4))
    }

    @Test
    fun aMixedSetTargetFoldsToOneSet() {
        assertEquals("120", foldDigits("1" + "٢" + "0", 4))
        assertEquals("120", foldDigits("1" + "২" + "०", 4))
    }

    @Test
    fun aDigitThePlatformWritesInMoreThanOneCharacterStaysAscii() {
        val wide = object : PlatformFormat {
            override fun languageTag() = "x"
            override fun localizedDigits(number: Int) = if (number == 5) "5\u200F" else number.toString()
            override fun clockTime(hour: Int, minute: Int) = "$hour:$minute"
        }
        assertEquals("514", localDigitsShown("514", wide))
        assertEquals("5:14", BoardTimeTransformation(wide).filter(AnnotatedString("514")).text.text)
    }
}
