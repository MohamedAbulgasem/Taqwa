package world.taqwa.app.design

import java.io.File
import java.nio.ByteBuffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The table [manropeMaps] reads is the fonts' own: every code point is Manrope's in the table
 * exactly when each of the five files the app ships maps it in its `cmap`. A Manrope that maps
 * more, or less, fails here instead of cutting a text into faces in the wrong places.
 *
 * In `androidHostTest`, the module's JVM unit tests, because it reads the font files from the file
 * system, as [world.taqwa.app.quran.QuranRepositoryDbTest] reads `quran.db`.
 */
class ManropeCoverageTest {

    private fun fontFiles(): List<File> {
        val moduleRelative = File("src/commonMain/composeResources/font")
        val dir = if (moduleRelative.isDirectory) moduleRelative else File("shared/src/commonMain/composeResources/font")
        val files = dir.listFiles { f -> f.name.startsWith("Manrope-") && f.name.endsWith(".ttf") }.orEmpty().sortedBy { it.name }
        assertEquals(5, files.size, "the five Manrope files in ${dir.absolutePath}")
        return files
    }

    @Test
    fun theTableIsEveryManropeFilesOwnCmap() {
        for (file in fontFiles()) {
            val mapped = cmapCodePoints(file.readBytes())
            assertEquals(678, mapped.size, "${file.name} maps 678 characters")
            val differ = (0..0x10FFFF).filter { (it in mapped) != manropeMaps(it) }
            assertTrue(differ.isEmpty(), "${file.name}: the table and the cmap differ at " + differ.take(20).joinToString { "U+" + it.toString(16).uppercase() })
        }
    }

    @Test
    fun arabicBengaliAndTheNarrowNoBreakSpaceAreNotManropes() {
        assertTrue(manropeMaps('a'.code) && manropeMaps('·'.code) && manropeMaps('İ'.code))
        for (c in listOf('ا', 'ل', 'ب', 'ক', ' ', 'ʿ')) assertTrue(!manropeMaps(c.code), "'$c' is not Manrope's")
    }

    /** The code points a TrueType file's Unicode `cmap` maps to a glyph (format 12 if it has one, else format 4). */
    private fun cmapCodePoints(font: ByteArray): Set<Int> {
        val b = ByteBuffer.wrap(font)
        val tables = b.getShort(4).toInt() and 0xFFFF
        val cmap = (0 until tables).map { 12 + 16 * it }.first { String(font, it, 4) == "cmap" }.let { b.getInt(it + 8) }
        val subtables = (0 until (b.getShort(cmap + 2).toInt() and 0xFFFF)).map { i ->
            val at = cmap + 4 + 8 * i
            Triple(b.getShort(at).toInt(), b.getShort(at + 2).toInt(), cmap + b.getInt(at + 4))
        }
        val result = mutableSetOf<Int>()
        val full = subtables.firstOrNull { (p, e, at) -> p == 3 && e == 10 && b.getShort(at).toInt() == 12 }
        if (full != null) {
            val at = full.third
            val groups = b.getInt(at + 12)
            for (g in 0 until groups) {
                val start = b.getInt(at + 16 + 12 * g)
                val end = b.getInt(at + 20 + 12 * g)
                result += start..end
            }
            return result
        }
        val at = subtables.first { (p, e, sub) -> p == 3 && e == 1 && b.getShort(sub).toInt() == 4 }.third
        val segments = (b.getShort(at + 6).toInt() and 0xFFFF) / 2
        val ends = at + 14
        val starts = ends + 2 * segments + 2
        val deltas = starts + 2 * segments
        val offsets = deltas + 2 * segments
        for (s in 0 until segments) {
            val end = b.getShort(ends + 2 * s).toInt() and 0xFFFF
            val start = b.getShort(starts + 2 * s).toInt() and 0xFFFF
            val delta = b.getShort(deltas + 2 * s).toInt()
            val offset = b.getShort(offsets + 2 * s).toInt() and 0xFFFF
            for (c in start..end) {
                if (c == 0xFFFF) continue
                val glyph = if (offset == 0) {
                    (c + delta) and 0xFFFF
                } else {
                    val g = b.getShort(offsets + 2 * s + offset + 2 * (c - start)).toInt() and 0xFFFF
                    if (g == 0) 0 else (g + delta) and 0xFFFF
                }
                if (glyph != 0) result += c
            }
        }
        return result
    }
}
