package world.taqwa.app.recitation

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import world.taqwa.app.quran.QuranRepository
import world.taqwa.app.quran.QuranRepositoryDbTest
import world.taqwa.app.quran.TextKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Read-aloud spec §3 held to every row of the bundled `quran.db`: what the voice would read in
 * all ten texts, all 6,236 ayahs. JVM-only for the same reason as [QuranRepositoryDbTest].
 */
class SpeechTextDbTest {

    private val repo = QuranRepository(
        driverFactory = { JdbcSqliteDriver("jdbc:sqlite:" + QuranRepositoryDbTest.dbFile().absolutePath) },
        io = Dispatchers.Unconfined,
    )

    private val texts = listOf(
        Triple("en.sahih", "en", TextKind.TRANSLATION),
        Triple("fr.hamidullah", "fr", TextKind.TRANSLATION),
        Triple("tr.diyanet", "tr", TextKind.TRANSLATION),
        Triple("id.indonesian", "id", TextKind.TRANSLATION),
        Triple("bn.bengali", "bn", TextKind.TRANSLATION),
        Triple("ur.junagarhi", "ur", TextKind.TRANSLATION),
        Triple("fa.khorramdel", "fa", TextKind.TRANSLATION),
        Triple("ms.basmeih", "ms", TextKind.TRANSLATION),
        Triple("hi.farooq", "hi", TextKind.TRANSLATION),
        Triple("ar.muyassar", "ar", TextKind.TAFSIR),
    )

    private suspend fun prepared(id: String, language: String, kind: TextKind): Map<Int, Map<Int, String>> =
        (1..114).associateWith { surah -> SpeechText.prepare(kind, language, surah, repo.translationTexts(id, surah)) }

    @Test
    fun muyassarKeepsNoQuotation() = runTest {
        prepared("ar.muyassar", "ar", TextKind.TAFSIR).forEach { (surah, spoken) ->
            spoken.forEach { (ayah, text) ->
                assertFalse('{' in text || '}' in text, "$surah:$ayah still has braces")
                Regex("\\(([^()]*)\\)").findAll(text).forEach { match ->
                    val inside = match.groupValues[1]
                    val letters = inside.count { it in 'ء'..'ي' }
                    val marks = inside.count { it in 'ً'..'ْ' || it == 'ٰ' }
                    assertTrue(letters == 0 || marks * 2 < letters, "$surah:$ayah still quotes: $inside")
                }
            }
        }
    }

    @Test
    fun muyassarDropsWhatItIntroducesAsAllahsWords() = runTest {
        val all = prepared("ar.muyassar", "ar", TextKind.TAFSIR)
        assertTrue("يتربصن" !in all.getValue(2).getValue(240), all.getValue(2).getValue(240))
        assertTrue("رميم" !in all.getValue(16).getValue(4), all.getValue(16).getValue(4))
        // The guards keep their words.
        listOf(
            Triple(4, 171, "كن"), Triple(55, 33, "لكم ذلك وأنتم لا تملكون"), Triple(3, 12, "بَدْر"), Triple(3, 13, "بَدْر"),
            Triple(3, 121, "أُحُد"), Triple(8, 30, "مكَّة"), Triple(51, 28, "سَارَةَ"),
        ).forEach { (surah, ayah, word) ->
            // A text given to a run of ayahs is read once, under the run's last.
            val spoken = all.getValue(surah).entries.first { it.key >= ayah }.value
            assertTrue(word in spoken, "$surah:$ayah lost $word")
        }
    }

    @Test
    fun muyassarDropsEveryOpeningLetterQuotation() = runTest {
        val all = prepared("ar.muyassar", "ar", TextKind.TAFSIR)
        listOf(10, 11, 12, 13, 14, 15, 19, 20, 26, 27, 28, 29, 30, 31, 32, 36, 38, 40, 41, 42, 43, 44, 45, 46, 50, 68)
            .forEach { surah ->
                val first = all.getValue(surah).entries.first().value
                assertTrue(first.startsWith("سبق"), "$surah opens with: ${first.take(30)}")
            }
    }

    @Test
    fun fatihaDropsItsQuotationsAndKeepsTheName() = runTest {
        val fatiha = SpeechText.prepare(TextKind.TAFSIR, "ar", 1, repo.translationTexts("ar.muyassar", 1))
        assertTrue(fatiha.getValue(2).startsWith("الثناء على الله"), fatiha.getValue(2).take(40))
        assertFalse("الرَّحْمَنِ" in fatiha.getValue(1))
        assertTrue("(اللهِ)" in fatiha.getValue(1))
    }

    @Test
    fun bengaliHasNoMangledReference() = runTest {
        prepared("bn.bengali", "bn", TextKind.TRANSLATION).forEach { (surah, spoken) ->
            spoken.forEach { (ayah, text) ->
                assertFalse(Regex("\\d{3,4};").containsMatchIn(text), "$surah:$ayah: $text")
            }
        }
    }

    @Test
    fun everyTextFitsAndNothingIsBlank() = runTest {
        texts.forEach { (id, language, kind) ->
            prepared(id, language, kind).forEach { (surah, spoken) ->
                spoken.forEach { (ayah, text) ->
                    assertTrue(text.isNotBlank(), "$id $surah:$ayah blank")
                    assertTrue(text.length <= SpeechText.MAX_CHARS, "$id $surah:$ayah is ${text.length}")
                }
            }
        }
    }

    @Test
    fun diyanetRunsAreReadOnce() = runTest {
        val raw = repo.translationTexts("tr.diyanet", 26)
        val spoken = SpeechText.prepare(TextKind.TRANSLATION, "tr", 26, raw)
        assertTrue(spoken.size < raw.size, "no run grouped: ${spoken.size} of ${raw.size}")
        // Every run is read after its last ayah: the ayah after a key never has the key's text.
        spoken.keys.forEach { n -> raw[n + 1]?.let { next -> assertFalse(next == raw[n], "26:$n is not a run's end") } }
    }

    @Test
    fun saheehReadsItsBracketsAsWords() = runTest {
        val fatiha = SpeechText.prepare(TextKind.TRANSLATION, "en", 1, repo.translationTexts("en.sahih", 1))
        assertEquals("All praise is due to Allah, Lord of the worlds", fatiha.getValue(2))
    }

    // ── The Quran's opening letters in translations (WP16; read-aloud spec §3.1) ─────────

    /** The 20 ayahs that are the disjoined letters and nothing else, in every translation. */
    private val lettersOnly = listOf(
        2 to 1, 3 to 1, 7 to 1, 19 to 1, 20 to 1, 26 to 1, 28 to 1, 29 to 1, 30 to 1, 31 to 1, 32 to 1,
        36 to 1, 40 to 1, 41 to 1, 42 to 1, 43 to 1, 44 to 1, 45 to 1, 46 to 1, 42 to 2,
    )

    /** The 10 ayahs that open with the letters and go on in words: surah to how the words begin. */
    private val afterTheLetters: Map<String, Map<Int, String>> = mapOf(
        "en" to mapOf(10 to "These are the ", 11 to "This is a Book", 12 to "These are the ", 13 to "These are the ", 14 to "This is a Book", 15 to "These are the ", 27 to "These are the ", 38 to "By the Qur'an ", 50 to "By the honored", 68 to "By the pen and"),
        "fr" to mapOf(10 to "Voici les vers", 11 to "C'est un Livre", 12 to "Tels sont les ", 13 to "Voici les vers", 14 to "(Voici) un liv", 15 to "Voici les vers", 27 to "Voici les vers", 38 to "Par le Coran, ", 50 to "Par le Coran g", 68 to "Par la plume e"),
        "tr" to mapOf(10 to "İşte bunlar hi", 11 to "Bu Kitap, haki", 12 to "Bunlar, gerçeğ", 13 to "Bunlar Kitap'ı", 14 to "Bu, Allah'ın i", 15 to "Bunlar Kitap'ı", 27 to "Bunlar Kuran'ı", 38 to "Öğüt veren Kur", 50 to "Şanlı Kuran'a ", 68 to "kalem ve onunl"),
        "id" to mapOf(10 to "Inilah ayat-ay", 11 to "(inilah) suatu", 12 to "Ini adalah aya", 13 to "Ini adalah aya", 14 to "(Ini adalah) K", 15 to "(Surat) ini ad", 27 to "(Surat) ini ad", 38 to "demi Al Quran ", 50 to "Demi Al Quran ", 68 to "demi kalam dan"),
        "bn" to mapOf(10 to "এগুলো হেকমতপূ", 11 to "এটি এমন এক কিত", 12 to "এগুলো সুস্পষ্", 13 to "এগুলো কিতাবের", 14 to "এটি একটি গ্রন্", 15 to "এগুলো পরিপূর্", 27 to "এগুলো আল-কোর", 38 to "শপথ উপদেশপূর্ণ", 50 to "সম্মানিত কোরআ", 68 to "শপথ কলমের এবং "),
        "fa" to mapOf(10 to "این آیه\u200Cهای کت", 11 to "(این قرآن) کتا", 12 to "این، آیه\u200Cهای ک", 13 to "اینها، آیه\u200Cهائ", 14 to "(این قرآن) کتا", 15 to "این آیه\u200Cهای کت", 27 to "این (کلام که آ", 38 to "سوگند به قرآن ", 50 to "سوگند به قرآن ", 68 to "سوگند به قلم! "),
        "ms" to mapOf(10 to "ini ialah ayat", 11 to "Al-Quran sebua", 12 to "Ini ialah ayat", 13 to "Ini ialah ayat", 14 to "Ini ialah Kita", 15 to "Ini ialah ayat", 27 to "Ini ialah ayat", 38 to "demi Al-Quran ", 50 to "Demi Al-Quran ", 68 to "Demi Pena dan "),
        "hi" to mapOf(10 to "ये तत्वदर्शिता", 11 to "यह एक किताब है", 12 to "ये स्पष्ट किता", 13 to "ये किताब की आय", 14 to "यह एक किताब है", 15 to "यह किताब अर्था", 27 to "ये आयतें है क़", 38 to "क़सम है, याददि", 50 to "गवाह है क़ुरआन", 68 to "गवाह है क़लम औ"),
        "ur" to mapOf(10 to "یہ پرحکمت کتاب", 11 to "یہ ایک ایسی کت", 12 to "یہ روشن کتاب ک", 13 to "یہ قرآن کی آیت", 14 to "یہ عالی شان کت", 15 to "یہ کتاب الٰہی ", 27 to "یہ آیتیں ہیں ق", 38 to "اس نصیحت والے ", 50 to "بہت بڑی شان وا", 68 to "قسم ہے قلم کی "),
    )

    private val opening = lettersOnly + afterTheLetters.values.first().keys.map { it to 1 }

    private fun readAloudTexts() = texts.filter { it.third == TextKind.TRANSLATION && it.second in afterTheLetters }

    @Test
    fun aLettersOnlyAyahReadsNothing() = runTest {
        readAloudTexts().forEach { (id, language, kind) ->
            lettersOnly.forEach { (surah, ayah) ->
                val text = repo.translationTexts(id, surah).getValue(ayah)
                assertEquals("", SpeechText.speakable(kind, language, surah, ayah, text), "$id $surah:$ayah")
            }
            val first = SpeechText.prepare(kind, language, 2, repo.translationTexts(id, 2))
            assertFalse(1 in first, "$id 2:1 has an entry")
        }
    }

    @Test
    fun anAyahThatOpensWithLettersIsReadFromItsFirstWord() = runTest {
        readAloudTexts().forEach { (id, language, kind) ->
            afterTheLetters.getValue(language).forEach { (surah, start) ->
                val text = repo.translationTexts(id, surah).getValue(1)
                val spoken = SpeechText.speakable(kind, language, surah, 1, text)
                assertTrue(spoken.startsWith(start), "$id $surah:1 is read from: ${spoken.take(30)}")
                assertTrue(spoken.length < text.length, "$id $surah:1 was not shortened")
            }
        }
    }

    @Test
    fun everyOtherAyahIsReadAsBefore() = runTest {
        readAloudTexts().forEach { (id, language, kind) ->
            (1..114).forEach { surah ->
                repo.translationTexts(id, surah).forEach { (ayah, text) ->
                    if ((surah to ayah) !in opening) {
                        // Surah 999 is outside every opening, so it is the pipeline without the letters rule.
                        assertEquals(
                            SpeechText.speakable(kind, language, 999, 1, text),
                            SpeechText.speakable(kind, language, surah, ayah, text),
                            "$id $surah:$ayah",
                        )
                    }
                }
            }
        }
    }
}
