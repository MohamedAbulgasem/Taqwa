package world.taqwa.app.recitation

import world.taqwa.app.quran.TextKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Read-aloud spec §3, rule by rule, on the bundled database's own sentences. */
class SpeechTextTest {

    private fun translation(language: String, text: String, surah: Int = 1, ayah: Int = 1) =
        SpeechText.speakable(TextKind.TRANSLATION, language, surah, ayah, text)

    private fun tafsir(surah: Int, ayah: Int, text: String) =
        SpeechText.speakable(TextKind.TAFSIR, "ar", surah, ayah, text)

    @Test
    fun `saheeh's brackets are read as words and its trailing dash is dropped`() {
        assertEquals(
            "All praise is due to Allah, Lord of the worlds",
            translation("en", "[All] praise is [due] to Allah, Lord of the worlds -"),
        )
    }

    @Test
    fun `urdu honorifics keep their words without the ornate brackets`() {
        assertEquals(
            "(حضرت) آدم علیہ السلام سے فرمایا",
            translation("ur", "(حضرت) آدم ﴿علیہ السلام﴾ سے فرمایا"),
        )
    }

    @Test
    fun `a verse quoted in braces is dropped with its reference`() {
        assertEquals(
            "وهي قوله تعالى: فتاب الله عليه.",
            tafsir(2, 37, "وهي قوله تعالى: {رَبَّنَا ظَلَمْنَا أَنْفُسَنَا (7:23)}، فتاب الله عليه."),
        )
    }

    @Test
    fun `a fully voweled quotation of the ayah is dropped`() {
        assertEquals(
            "الثناء على الله بصفاته.",
            tafsir(1, 2, "(الحَمْدُ للهِ رَبِّ العَالَمِينَ) الثناء على الله بصفاته."),
        )
    }

    @Test
    fun `a lightly voweled name stays because it is the sentence's subject`() {
        assertEquals("(اللهِ) علم على الرب", tafsir(1, 1, "(اللهِ) علم على الرب"))
    }

    @Test
    fun `what the tafsir introduces as Allah's words is dropped after each opener`() {
        val quoted = listOf("(والذين يتوفون منكم)", "\"مَن يُحْيِ الْعِظَامَ\"")
        listOf("منسوخة بقوله تعالى:", "كما في قوله تعالى:", "كقوله:", "قال تعالى:").forEach { opener ->
            quoted.forEach { quote ->
                val spoken = tafsir(2, 240, "وهذه الآية $opener $quote، فتاب الله عليه.")
                assertTrue(opener in spoken, "$opener lost: $spoken")
                assertTrue("يتوفون" !in spoken && "يُحْيِ" !in spoken, "$opener $quote still read: $spoken")
                assertTrue(spoken.endsWith("فتاب الله عليه."), "words lost after $opener: $spoken")
            }
        }
    }

    @Test
    fun `an explanation after a braced quotation is not swallowed by the opener`() {
        assertEquals(
            "وهي قوله تعالى: (وهي توبة آدم) فتاب الله عليه.",
            tafsir(2, 37, "وهي قوله تعالى: {رَبَّنَا ظَلَمْنَا أَنْفُسَنَا} (وهي توبة آدم) فتاب الله عليه."),
        )
    }

    @Test
    fun `a bare qawlu before one quoted word stays`() {
        assertEquals("وهي قوله: \"كن\"، فكان", tafsir(4, 171, "وهي قوله: \"كن\"، فكان"))
    }

    @Test
    fun `taala before a parenthesis with no colon stays`() {
        assertEquals("فتعالى (وأنَّى لكم ذلك) أمر", tafsir(55, 33, "فتعالى (وأنَّى لكم ذلك) أمر"))
        assertTrue("(وأنى لكم ذلك)" in tafsir(55, 33, "قال تعالى (وأنى لكم ذلك) أمر"))
    }

    @Test
    fun `a single quoted name after no opener stays`() {
        assertEquals("غزوة \"بَدْر\" كانت", tafsir(3, 12, "غزوة \"بَدْر\" كانت"))
    }

    @Test
    fun `an explanation in parentheses is read`() {
        assertEquals("(وهم المسلمون) والذين هادوا", tafsir(5, 69, "(وهم المسلمون) والذين هادوا"))
    }

    @Test
    fun `a surah's opening letters are dropped at its opening`() {
        assertEquals(
            "سبق الكلام على الحروف المقطَّعة في أول سورة البقرة.",
            tafsir(10, 1, "(الر) سبق الكلام على الحروف المقطَّعة في أول سورة البقرة."),
        )
        assertEquals("سبق الكلام.", tafsir(42, 1, "(حم * عسق) سبق الكلام."))
        assertEquals("سبق الكلام.", tafsir(29, 1, "الم: سبق الكلام."))
    }

    @Test
    fun `the same letters elsewhere are read`() {
        assertEquals("(الم) كلمة", tafsir(5, 1, "(الم) كلمة"))
        assertEquals("(الله) ربنا", tafsir(2, 1, "(الله) ربنا"))
    }

    @Test
    fun `bengali's mangled character references are repaired`() {
        assertEquals("চিহিত ঘোড়ার", translation("bn", "চিহিߦ#2468; ঘোড়ার"))
        assertEquals("কতৃক নির্ধারিত", translation("bn", "কতৃꦣ2453; নির্ধারিত"))
        assertEquals("প্রজ্জিত করে", translation("bn", "প্রজ্জ?482;িত করে"))
    }

    @Test
    fun `other languages keep their digits`() {
        assertEquals("Kami angkat 12 orang pemimpin", translation("id", "Kami angkat 12 orang pemimpin"))
    }

    @Test
    fun `transliteration is never read`() {
        assertEquals("", SpeechText.speakable(TextKind.TRANSLITERATION, "en", 1, 1, "Bismi Allahi"))
        assertEquals(emptyMap(), SpeechText.prepare(TextKind.TRANSLITERATION, "en", 1, mapOf(1 to "Bismi")))
    }

    @Test
    fun `a run of ayahs sharing one text is read once after its last ayah`() {
        assertEquals(
            mapOf(124 to "Aynı metin.", 125 to "Başka."),
            SpeechText.prepare(TextKind.TRANSLATION, "tr", 26, mapOf(123 to "Aynı metin.", 124 to "Aynı metin.", 125 to "Başka.")),
        )
    }

    @Test
    fun `the same text on ayahs that are not neighbours is read twice`() {
        assertEquals(
            mapOf(1 to "Same.", 3 to "Same."),
            SpeechText.prepare(TextKind.TRANSLATION, "en", 1, mapOf(1 to "Same.", 3 to "Same.")),
        )
    }

    @Test
    fun `a text that is all quotation leaves nothing to read`() {
        assertEquals(emptyMap(), SpeechText.prepare(TextKind.TAFSIR, "ar", 1, mapOf(1 to "(الرَّحْمَنِ)")))
    }

    @Test
    fun `an overlong text is cut at a sentence end`() {
        val long = "Sentence one is here. ".repeat(300)
        val spoken = translation("en", long)
        assertTrue(spoken.length <= SpeechText.MAX_CHARS, "length ${spoken.length}")
        assertTrue(spoken.endsWith("."))
    }

    @Test
    fun `the estimate is characters over the language's rate and at least a second`() {
        assertEquals(10_000L, SpeechText.estimateMs("a".repeat(160), "en"))
        assertEquals(10_000L, SpeechText.estimateMs("a".repeat(130), "ar"))
        assertEquals(10_000L, SpeechText.estimateMs("a".repeat(130), "fa"))
        assertEquals(10_000L, SpeechText.estimateMs("a".repeat(140), "ms"))
        assertEquals(10_000L, SpeechText.estimateMs("a".repeat(120), "hi"))
        assertEquals(1_000L, SpeechText.estimateMs("short", "en"))
    }

    // ── The Quran's opening letters in translations (WP16; read-aloud spec §3.1) ─────────

    @Test
    fun `urdu's opening letters are never read and a letters-only ayah reads nothing`() {
        assertEquals("", translation("ur", "الم", 2, 1))
        assertEquals("", translation("ur", "یٰس", 36, 1))
        assertEquals("", translation("ur", "کہیعص", 19, 1))
        assertEquals("", translation("ur", "عسق", 42, 2))
        assertEquals(emptyMap(), SpeechText.prepare(TextKind.TRANSLATION, "ur", 2, mapOf(1 to "الم")))
    }

    @Test
    fun `urdu's mixed opening ayah is read from its first word`() {
        assertEquals("یہ پرحکمت کتاب کی آیتیں ہیں", translation("ur", "الرٰ۔ یہ پرحکمت کتاب کی آیتیں ہیں", 10, 1))
        assertEquals("یہ قرآن کی آیتیں ہیں، اور جو کچھ آپ کی طرف آپ کے رب کی جانب سے اتارا جاتا ہے، سب حق ہے لیکن اکثر لوگ ایمان نہیں ﻻتے", translation("ur", "ا ل م رٰ۔ یہ قرآن کی آیتیں ہیں، اور جو کچھ آپ کی طرف آپ کے رب کی جانب سے اتارا جاتا ہے، سب حق ہے لیکن اکثر لوگ ایمان نہیں ﻻتے", 13, 1))
        assertEquals("اس نصیحت والے قرآن کی قسم", translation("ur", "ص! اس نصیحت والے قرآن کی قسم", 38, 1))
    }

    @Test
    fun `urdu's letters elsewhere are read`() {
        assertEquals("الم", translation("ur", "الم", 2, 2))
        assertEquals("الم", translation("ur", "الم", 5, 1))
        assertEquals("الم کا ذکر", translation("ur", "الم کا ذکر", 5, 1))
    }

    @Test
    fun `urdu's ayah after a letters-only opening keeps its entry`() {
        assertEquals(
            mapOf(2 to "ذٰلک"),
            SpeechText.prepare(TextKind.TRANSLATION, "ur", 2, mapOf(1 to "الم", 2 to "ذٰلک")),
        )
    }

    @Test
    fun `english's letter names are never read and a letters-only ayah reads nothing`() {
        assertEquals("", translation("en", "Alif, Lam, Meem.", 2, 1))
        assertEquals("", translation("en", "Ya, Seen.", 36, 1))
        assertEquals("", translation("en", "Kaf, Ha, Ya, 'Ayn, Sad.", 19, 1))
        assertEquals("", translation("en", "'Ayn, Seen, Qaf.", 42, 2))
        assertEquals(emptyMap(), SpeechText.prepare(TextKind.TRANSLATION, "en", 2, mapOf(1 to "Alif, Lam, Meem.")))
    }

    @Test
    fun `english's mixed opening ayah is read from its first word`() {
        assertEquals("These are the verses of the wise Book", translation("en", "Alif, Lam, Ra. These are the verses of the wise Book", 10, 1))
        assertEquals("These are the verses of the Book; and what has been revealed to you from your Lord is the truth, but most of the people do not believe.", translation("en", "Alif, Lam, Meem, Ra. These are the verses of the Book; and what has been revealed to you from your Lord is the truth, but most of the people do not believe.", 13, 1))
        assertEquals("By the pen and what they inscribe,", translation("en", "Nun. By the pen and what they inscribe,", 68, 1))
    }

    @Test
    fun `english's letter names elsewhere are read`() {
        assertEquals("Alif, Lam, Meem.", translation("en", "Alif, Lam, Meem.", 2, 2))
        assertEquals("Alif, Lam, Meem.", translation("en", "Alif, Lam, Meem.", 5, 1))
    }

    @Test
    fun `a word that only begins like a letter name is read`() {
        assertEquals("Hamza was there.", translation("en", "Hamza was there.", 40, 1))
        assertEquals("Yasir said so.", translation("en", "Yasir said so.", 36, 1))
    }

    @Test
    fun `every other language drops its own letter names at the opening`() {
        assertEquals("Voici les versets du Livre plein de sagesse.", translation("fr", "Alif, Lâm, Râ. Voici les versets du Livre plein de sagesse.", 10, 1))
        assertEquals("", translation("fr", "Yâ Sîn.", 36, 1))
        assertEquals("İşte bunlar hikmetli Kitap'ın ayetleridir.", translation("tr", "Elif, Lam, Ra. İşte bunlar hikmetli Kitap'ın ayetleridir.", 10, 1))
        assertEquals("Inilah ayat-ayat Al Quran yang mengandung hikmah.", translation("id", "Alif laam raa. Inilah ayat-ayat Al Quran yang mengandung hikmah.", 10, 1))
        assertEquals("এগুলো কিতাবের আয়াত। যা কিছু আপনার পালনকর্তার পক্ষ থেকে অবতীর্ণ হয়েছে, তা সত্য। কিন্তু অধিকাংশ মানুষ এতে বিশ্বাস করে না।", translation("bn", "আলিফ-লাম-মীম-রা; এগুলো কিতাবের আয়াত। যা কিছু আপনার পালনকর্তার পক্ষ থেকে অবতীর্ণ হয়েছে, তা সত্য। কিন্তু অধিকাংশ মানুষ এতে বিশ্বাস করে না।", 13, 1))
        assertEquals("", translation("bn", "আইন, সীন ক্বা-ফ।", 42, 2))
        assertEquals("این آیه\u200Cهای کتاب استواری است (که هر چند از همین نوع حرفها فراهم آمده است، نمی\u200Cتوانید همانند آن را بسازید. از استحکام و نظم و نظام برخوردار است و باطل و خرافه و هزل بدان راه ندارد، و پر است از سخنان حکمت\u200Cآمیزی که سود دنیا و آخرت مردم را دربر دارد).", translation("fa", "الف. لام. را. این آیه\u200Cهای کتاب استواری است (که هر چند از همین نوع حرفها فراهم آمده است، نمی\u200Cتوانید همانند آن را بسازید. از استحکام و نظم و نظام برخوردار است و باطل و خرافه و هزل بدان راه ندارد، و پر است از سخنان حکمت\u200Cآمیزی که سود دنیا و آخرت مردم را دربر دارد).", 10, 1))
        assertEquals("", translation("fa", "حا. میم ...", 41, 1))
        assertEquals("ini ialah ayat-ayat Kitab (Al-Quran) yang mengandungi hikmat-hikmat dan kebenaran yang tetap teguh.", translation("ms", "Alif, Laam Raa' ini ialah ayat-ayat Kitab (Al-Quran) yang mengandungi hikmat-hikmat dan kebenaran yang tetap teguh.", 10, 1))
        assertEquals("ये तत्वदर्शितायुक्त किताब की आयतें हैं", translation("hi", "अलिफ़॰ लाम॰ रा॰। ये तत्वदर्शितायुक्त किताब की आयतें हैं", 10, 1))
        assertEquals("", translation("hi", "ता॰ हा॰।", 20, 1))
    }
}
