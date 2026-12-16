package world.taqwa.app.wear.face

import java.io.File
import java.text.Normalizer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.w3c.dom.Comment
import org.w3c.dom.Element
import world.taqwa.app.wear.complication.TestXml

/**
 * The Taqwa face's own words (plan 5 Task 8): what the watch system shows of the face from the
 * face's resources, in the watch's language and before any feed (spec 1.3). That is the face's name
 * in the face picker, and the face editor's style, colour and slot names: [NAMES], all nineteen in
 * each of the ten folders, `values` and the phone's nine others (Android spells Indonesian `in`).
 *
 * The face's name and "Next prayer" are the phone's own words. The fixed slots the pickers also
 * list are named as the watch app names their sources there. The first seven languages' other
 * phrases have had their native review (plan 5 Task 11), and spec 1.3's Arabic style and colour
 * names were read and approved by Mohamed at M8 (6 November 2026), so no comment marks a draft any
 * more. Persian's, Malay's and Hindi's came for 1.9.0 (Mohamed's go-ahead of 7 December 2026): the
 * styles and colours as each language's website names them, each in its own words ([WEBSITE_NAMES];
 * Malay's and Hindi's in Latin until his call of 8 December 2026), and the other phrases in
 * the words their watch app, phone and website already have, Persian in its own letters and Hindi
 * with its nukta as the app writes it, but for three new to the app's texts: Persian's «فاز» and
 * Malay's «fasa», a moon's phase, and Hindi's «बायाँ» and «दायाँ», the direct forms of the watch's
 * «बाएँ» and «दाएँ».
 */
class FaceStringsTest {

    private val faceRes = File(System.getProperty("taqwa.faceRes") ?: "../watchface/src/main/res")
    private val wearRes = File(System.getProperty("taqwa.wearRes") ?: "src/main/res")
    private val phoneRes = File(System.getProperty("taqwa.phoneRes") ?: "../androidApp/src/main/res")

    @Test
    fun everyNameTheFaceShowsIsInEveryLanguage() {
        val english = strings(faceRes, "values")
        assertEquals(NAMES, namesTheFaceShows(), "the names the face picker and watchface.xml show")
        assertEquals(NAMES, english.keys, "values/strings.xml holds the names the face shows, and no other")
        assertEquals(9, FOLDERS.size, "the phone's nine languages beside English")
        for (folder in FOLDERS) {
            val words = strings(faceRes, folder)
            assertEquals(NAMES, words.keys, "$folder holds the nineteen names")
            for ((name, value) in words) assertTrue(value.isNotBlank(), "$folder $name is empty")
        }
    }

    /** Persian's own letters, as `PersianLetters` writes them: the Persian yeh and keheh, never Arabic's. */
    @Test
    fun persianIsWrittenInPersianLetters() {
        for ((name, value) in strings(faceRes, "values-fa")) {
            for (letter in ARABIC_ONLY) assertFalse(letter in value, "values-fa $name holds U+%04X".format(letter.code))
        }
        assertTrue('\u200C' in strings(faceRes, "values-fa").getValue("accent_sage"), "accent_sage keeps its zero-width non-joiner")
    }

    /** Hindi's nukta letters as the app's own Hindi writes them: the letter and U+093C (NFC). */
    @Test
    fun hindiWritesItsNuktaAsTheAppDoes() {
        for ((name, value) in strings(faceRes, "values-hi")) {
            assertTrue(Normalizer.isNormalized(value, Normalizer.Form.NFC), "values-hi $name is not NFC")
            assertFalse(value.any { it in '\u0958'..'\u095F' }, "values-hi $name holds a precomposed nukta letter")
        }
        assertTrue("\u091C\u093C" in strings(faceRes, "values-hi").getValue("slot_next_prayer"), "slot_next_prayer writes za as ja and the nukta")
    }

    /**
     * No value holds a format character (Unicode's Cf: the bidi marks, embeddings and isolates, the
     * joiners, a byte-order mark), which the watch draws as nothing or lets reorder a line, but for the
     * zero-width non-joiner (U+200C) Persian writes inside its words, and that in values-fa alone.
     */
    @Test
    fun noValueHoldsAFormatCharacterButPersiansNonJoiner() {
        val stray = mutableListOf<String>()
        for (folder in listOf("values") + FOLDERS) {
            for ((key, value) in strings(faceRes, folder)) {
                for (c in value.codePoints().toArray()) {
                    if (Character.getType(c) != Character.FORMAT.toInt()) continue
                    if (folder != "values-fa" || c != 0x200C) stray += "$folder $key U+%04X".format(c)
                }
            }
        }
        assertEquals(emptyList<String>(), stray, "format characters in the face's words")
    }

    @Test
    fun theStylesAndColoursAreNamedAsEachWebsiteNamesThem() {
        for ((folder, names) in WEBSITE_NAMES) {
            assertEquals(STYLES_AND_COLOURS.toSet(), names.keys, "$folder: the website's names of all eight")
            val words = strings(faceRes, folder)
            for ((key, name) in names) assertEquals(name, words.getValue(key), "$folder $key")
        }
    }

    @Test
    fun indonesianIsValuesInAlone() {
        assertFalse(File(faceRes, "values-id").exists(), "no values-id: Android resources spell Indonesian 'in'")
        assertTrue(File(faceRes, "values-in/strings.xml").isFile)
    }

    @Test
    fun theWordsThePhoneHasAreThePhones() {
        for (folder in listOf("values") + FOLDERS) {
            val face = strings(faceRes, folder)
            val phone = strings(phoneRes, folder)
            for ((key, phoneKey) in FROM_THE_PHONE) {
                assertEquals(phone.getValue(phoneKey), face.getValue(key), "$folder $key is the phone's $phoneKey")
            }
        }
    }

    @Test
    fun theFixedSlotsAreNamedAsThePickersNameTheirSources() {
        for (folder in listOf("values") + FOLDERS) {
            val face = strings(faceRes, folder)
            val watch = strings(wearRes, folder)
            for ((key, watchKey) in AS_THE_PICKERS) {
                assertEquals(watch.getValue(watchKey), face.getValue(key), "$folder $key is the watch app's $watchKey")
            }
        }
    }

    @Test
    fun theArabicStylesAndColoursAreSpecOnePointThreesTable() {
        val arabic = strings(faceRes, "values-ar")
        for ((key, name) in SPEC_ARABIC) assertEquals(name, arabic.getValue(key), "values-ar $key")
    }

    /**
     * Since M8 (6 November 2026) the first seven languages' phrases have had their native review, and
     * Persian's, Malay's and Hindi's came unmarked for 1.9.0, as the watch app's own did, so no comment
     * in the nine other languages marks one as a draft: a draft added later is held back here until it
     * is read.
     */
    @Test
    fun noPhraseIsMarkedADraftSinceTheNativeReview() {
        for (folder in FOLDERS) {
            val root = TestXml.parse(File(faceRes, "$folder/strings.xml"))
            val nodes = (0 until root.childNodes.length).map { root.childNodes.item(it) }
            assertTrue(nodes.any { it is Element && it.tagName == "string" }, "$folder has its strings")
            for (node in nodes.filterIsInstance<Comment>()) {
                assertFalse(DRAFT_MARK.containsMatchIn(node.data), "$folder: a comment marks a draft: ${node.data.trim()}")
            }
        }
    }

    @Test
    fun noValueHoldsAStraightApostrophe() {
        for (folder in listOf("values") + FOLDERS) {
            for ((key, value) in strings(faceRes, folder)) {
                assertFalse('\'' in value, "$folder $key: write ’, not a straight apostrophe")
            }
        }
    }

    /**
     * The string names the face shows: its label in the face picker (its manifest), and the
     * `displayName` and `screenReaderText` of watchface.xml, which name a string resource bare.
     */
    private fun namesTheFaceShows(): Set<String> {
        val manifest = TestXml.parse(File(faceRes.parentFile, "AndroidManifest.xml"))
        val label = (manifest.getElementsByTagName("application").item(0) as Element)
            .getAttributeNS(ANDROID, "label").removePrefix("@string/")
        val face = TestXml.parse(File(faceRes, "raw/watchface.xml"))
        val all = face.getElementsByTagName("*")
        val named = (0 until all.length).map { all.item(it) as Element }
            .flatMap { listOf(it.getAttribute("displayName"), it.getAttribute("screenReaderText")) }
            .filter { RESOURCE_NAME.matches(it) }
        return (named + label).toSet()
    }

    private fun strings(res: File, folder: String): Map<String, String> {
        val root = TestXml.parse(File(res, "$folder/strings.xml"))
        val list = root.getElementsByTagName("string")
        return (0 until list.length).map { list.item(it) as Element }.associate { it.getAttribute("name") to it.textContent }
    }

    private companion object {
        /** The phone's nine languages beside English, the face's `values`: ten folders in all. */
        val FOLDERS = listOf("ar", "fr", "tr", "in", "ur", "bn", "fa", "ms", "hi").map { "values-$it" }

        /** The nineteen names the face shows: its name, the editor's style and colour, and its slots. */
        val NAMES = setOf(
            "watch_face_name",
            "style", "style_arch", "style_ring", "style_sun", "style_moon",
            "accent", "accent_amber", "accent_pearl", "accent_sage", "accent_night",
            "slot_next_prayer", "slot_day", "slot_dates", "slot_dates_short", "slot_countdown", "slot_day_dial",
            "slot_left", "slot_right",
        )

        val STYLES_AND_COLOURS = listOf(
            "style_arch", "style_ring", "style_sun", "style_moon", "accent_amber", "accent_pearl", "accent_sage", "accent_night",
        )

        /**
         * The styles and colours as the Persian, Malay and Hindi websites name them (the watch section
         * of site/pages/fa/, ms/ and hi/home.html), each in its own words: Malay's and Hindi's since
         * Mohamed's call of 8 December 2026, in Latin before it.
         */
        val WEBSITE_NAMES = mapOf(
            "values-fa" to mapOf(
                "style_arch" to "محراب",
                "style_ring" to "حلقه",
                "style_sun" to "خورشید",
                "style_moon" to "ماه",
                "accent_amber" to "کهربایی",
                "accent_pearl" to "مرواریدی",
                "accent_sage" to "مریم\u200Cگلی",
                "accent_night" to "شب",
            ),
            "values-ms" to mapOf(
                "style_arch" to "Gerbang",
                "style_ring" to "Cincin",
                "style_sun" to "Matahari",
                "style_moon" to "Bulan",
                "accent_amber" to "Ambar",
                "accent_pearl" to "Mutiara",
                "accent_sage" to "Hijau sage",
                "accent_night" to "Malam",
            ),
            "values-hi" to mapOf(
                "style_arch" to "मेहराब",
                "style_ring" to "घेरा",
                "style_sun" to "सूरज",
                "style_moon" to "चाँद",
                "accent_amber" to "एम्बर",
                "accent_pearl" to "मोती",
                "accent_sage" to "हल्का हरा",
                "accent_night" to "रात",
            ),
        )

        /** Arabic's yeh, alef maqsura and kaf, which Persian writes as its own yeh and keheh. */
        val ARABIC_ONLY = listOf('\u064A', '\u0649', '\u0643')
        /** What marked a draft until M8, in the six languages' comments, in any of its forms. */
        val DRAFT_MARK = Regex("draft|native review", RegexOption.IGNORE_CASE)
        const val ANDROID = "http://schemas.android.com/apk/res/android"
        val RESOURCE_NAME = Regex("[a-z][a-z0-9_]*")

        /** The face's strings that are the phone's own words, by the phone's key in `androidApp`. */
        val FROM_THE_PHONE = mapOf("watch_face_name" to "app_name", "slot_next_prayer" to "widget_small_label")

        /** The fixed slots whose sources the pickers list, by the watch app's key for that source. */
        val AS_THE_PICKERS = mapOf(
            "slot_next_prayer" to "complication_next_prayer",
            "slot_day" to "complication_day",
            "slot_dates" to "complication_dates",
        )

        /** Spec 1.3's table of the Arabic names, which Mohamed approved at M8 (6 November 2026). */
        val SPEC_ARABIC = mapOf(
            "style_arch" to "المحراب",
            "style_ring" to "الحلقة",
            "style_sun" to "الشمس",
            "style_moon" to "القمر",
            "accent_amber" to "كهرماني",
            "accent_pearl" to "لؤلؤي",
            "accent_sage" to "ميرمية",
            "accent_night" to "ليلي",
        )
    }
}
