package world.taqwa.app.city

import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The city search's three tiers on the real bundle (the owner's decision of 25 November 2026): a city is found by
 * the start of its name, then by the start of a later word of it, then by its start with every space left out, each
 * tier in the list's own order. Two searches broke that day when city names were put right — Georgetown under
 * Indonesian, «عنتاب» under Arabic — and outside Indonesian "georgetown" had never found George Town.
 *
 * Reads `cities.csv` and the name files from the module's Compose resources, as [CityNamesBundleTest] does.
 */
class CitySearchBundleTest {

    private fun files(): File {
        val moduleRelative = File("src/commonMain/composeResources/files")
        return if (moduleRelative.isDirectory) moduleRelative else File("shared/src/commonMain/composeResources/files")
    }

    private val repo = CityRepository(
        loadCsv = { File(files(), "cities.csv").readText() },
        loadNames = { language -> File(files(), "city-names-$language.csv").readText() },
    )

    /** Each bundled city's place in the list (population descending), by id: the order inside a tier. */
    private val rowOf: Map<Int, Int> by lazy {
        File(files(), "cities.csv").readLines().drop(1).filter { it.isNotBlank() }
            .mapIndexed { row, line -> line.substringBefore(',').toInt() to row }
            .toMap()
    }

    private suspend fun ids(languageTag: String, query: String, limit: Int = 30): List<Int> {
        repo.setLanguage(languageTag)
        return repo.search(query, limit).map { it.id }
    }

    @Test
    fun georgetownFindsGeorgeTownPenangInIndonesian() = runTest {
        // Penang's capital has Indonesian's own spelling, George Town, since 25 November, where GeoNames had
        // Georgetown: a reader who typed it as before found other Georgetowns but not Penang's.
        val found = ids("id-ID", "Georgetown")
        assertTrue(GEORGE_TOWN_PENANG in found, "$found")
    }

    @Test
    fun aLaterWordFindsGaziantepInArabic() = runTest {
        // Gaziantep is «غازي عنتاب» since 25 November, where GeoNames had «عنتاب» alone.
        val found = ids("ar-LY", "عنتاب")
        assertTrue(GAZIANTEP in found, "$found")
    }

    @Test
    fun yorkListsYorkBeforeNewYorkCity() = runTest {
        val found = ids("en", "york")
        val york = found.indexOf(YORK)
        // New York City is thousands of rows above York in the list, but only a later word of its name matches.
        val newYork = found.indexOf(NEW_YORK_CITY)
        assertTrue(york >= 0 && newYork >= 0, "both found: $found")
        assertTrue(york < newYork, "York first: $found")
    }

    @Test
    fun aNameTypedWithoutItsSpacesIsFound() = runTest {
        for ((city, languageTag, query) in listOf(
            Triple(KUALA_LUMPUR, "en", "kualalumpur"),
            Triple(GEORGE_TOWN_PENANG, "en", "georgetown"),
            Triple(CAPE_TOWN, "ar-LY", "كيبتاون"),
        )) {
            val found = ids(languageTag, query)
            assertTrue(city in found, "$languageTag $query: $found")
        }
    }

    @Test
    fun aNameTypedWithItsSpaceStillFindsIt() = runTest {
        val found = ids("en", "george town")
        assertEquals(GEORGE_TOWN_PENANG, found.first())
        // The Georgetowns written as one word follow it, Guyana's capital among them.
        assertTrue(found.indexOf(GEORGETOWN_GUYANA) > 0, "$found")
    }

    /**
     * The order the KDoc promises, checked result by result against the rule itself: each result's tier from its
     * two names, then its place in the list, must rise from one result to the next. A prefix match below a word or
     * spaceless one, a tier out of the list's order or a city listed twice each break the rise.
     */
    @Test
    fun aPrefixMatchIsNeverPushedBelowAWordOrSpacelessMatch() = runTest {
        for ((languageTag, query) in SPANNING) {
            repo.setLanguage(languageTag)
            val language = languageTag.substringBefore('-').lowercase()
            val q = CityText.fold(query, language)
            val order = repo.search(query, limit = 300).map { city ->
                val local = city.localizedName?.let { tier(CityText.fold(it, language), q) } ?: NO_MATCH
                minOf(tier(city.foldedName, q), local) to rowOf.getValue(city.id)
            }
            assertTrue(order.none { it.first == NO_MATCH }, "$languageTag $query: a result that does not match: $order")
            assertEquals(order.sortedWith(compareBy({ it.first }, { it.second })).distinct(), order, "$languageTag $query")
            // And every match is there: the whole list worked out from the files by the rule alone.
            assertEquals(expected(languageTag, query, 300), repo.search(query, limit = 300).map { it.id }, "$languageTag $query")
        }
        // Hand-checked on the bundle: a search in the list's order alone would put San Jose and Cape Town first.
        assertEquals(SANJO, ids("en", "sanjo").first())
        val town = ids("en", "town")
        assertTrue(town.indexOf(TOWNSVILLE) in 0 until town.indexOf(CAPE_TOWN), "Townsville before Cape Town: $town")
    }

    @Test
    fun aBengaliQueryFindsCairoWhicheverWayItsYaIsWritten() = runTest {
        // GeoNames wrote Cairo's ya-nukta precomposed; the bundle holds Unicode's composed form (NFC), and a keyboard
        // may type either.
        for (query in listOf("\u0995\u09BE\u09DF\u09B0\u09CB", "\u0995\u09BE\u09AF\u09BC\u09B0\u09CB")) {
            assertTrue(CAIRO in ids("bn-BD", query), query)
        }
    }

    @Test
    fun aPersianNameTypedOnAnArabicKeyboardFindsTheCity() = runTest {
        // The Persian names write the Persian yeh and keheh; an Arabic keyboard types its own.
        assertTrue(SHIRAZ in ids("fa-IR", "\u0634\u064A\u0631\u0627\u0632"))
        assertTrue(KABUL in ids("fa-IR", "\u0643\u0627\u0628\u0644"))
    }

    @Test
    fun aPersianNameWithANonJoinerIsFoundWithOrWithoutIt() = runTest {
        // Khorramabad's and Cape Town's Persian names hold a zero-width non-joiner, which many keyboards never type: a
        // reader types the two parts run together or with a space between them.
        for (query in listOf("\u062E\u0631\u0645\u200C\u0622\u0628\u0627\u062F", "\u062E\u0631\u0645\u0622\u0628\u0627\u062F", "\u062E\u0631\u0645 \u0622\u0628\u0627\u062F")) {
            assertTrue(KHORRAMABAD in ids("fa-IR", query), query)
        }
        assertTrue(CAPE_TOWN in ids("fa-IR", "\u06A9\u06CC\u067E\u062A\u0627\u0648\u0646"))
    }

    @Test
    fun aHindiNameIsFoundWithOrWithoutItsNukta() = runTest {
        assertTrue(BAGHDAD in ids("hi-IN", "\u092C\u0917\u0926\u093E\u0926"))
        assertTrue(BENGHAZI in ids("hi-IN", "\u092C\u0947\u0928\u0917\u093E\u091C\u0940"))
    }

    @Test
    fun theOtherLanguagesFoldTheirNamesAsBefore() {
        // Only Persian, Hindi and Urdu take the translation search's fold: every name of these other files folds as it did.
        for (language in listOf("ar", "id", "bn", "tr", "fr", "ms")) {
            val changed = File(files(), "city-names-$language.csv").readLines().drop(1).filter { it.isNotBlank() }
                .map { it.substringAfter(',') }
                .filter { CityText.fold(it, language) != CityText.fold(it) }
            assertEquals(emptyList(), changed, language)
        }
    }

    @Test
    fun noCityAppearsTwiceAndTheLimitHolds() = runTest {
        for ((languageTag, query) in SPANNING) {
            val all = ids(languageTag, query, limit = 300)
            assertEquals(all.distinct(), all, "$languageTag $query")
            // Each limit takes the head of the whole tiered list: no early stop drops a match a later one would show.
            for (limit in listOf(1, 5, 30)) {
                assertEquals(all.take(limit), ids(languageTag, query, limit), "$languageTag $query, limit $limit")
            }
        }
        // Under Indonesian New York City matches by both its names, its English one's start and its Indonesian one's
        // (Kota New York) later word: it is listed once, at the first tier.
        val found = ids("id-ID", "new york")
        assertEquals(NEW_YORK_CITY, found.first())
        assertEquals(1, found.count { it == NEW_YORK_CITY })
    }

    /** The rule applied by brute force to the bundle's files: every match by its better tier, then its row. */
    private fun expected(languageTag: String, query: String, limit: Int): List<Int> {
        val language = languageTag.substringBefore('-').lowercase()
        val q = CityText.fold(query, language)
        val local: Map<Int, String> = if (language == "en") emptyMap() else
            File(files(), "city-names-$language.csv").readLines().drop(1).filter { it.isNotBlank() }
                .associate { it.substringBefore(',').toInt() to CityText.fold(it.substringAfter(','), language) }
        return File(files(), "cities.csv").readLines().drop(1).filter { it.isNotBlank() }
            .mapIndexedNotNull { row, line ->
                val id = line.substringBefore(',').toInt()
                val best = minOf(tier(CityText.fold(line.split(',')[1]), q), local[id]?.let { tier(it, q) } ?: NO_MATCH)
                if (best == NO_MATCH) null else Triple(best, row, id)
            }
            .sortedWith(compareBy({ it.first }, { it.second }))
            .take(limit)
            .map { it.third }
    }

    /**
     * The tier the rule gives a folded name for a folded query, worked out with plain string functions: 1 the
     * name's start, 2 a later word's (the query after a space), 3 the name's start with no spaces in either.
     */
    private fun tier(name: String, query: String): Int = when {
        name.startsWith(query) -> 1
        " $query" in name -> 2
        name.replace(" ", "").startsWith(query.replace(" ", "")) -> 3
        else -> NO_MATCH
    }

    // WP31 (city search punctuation), a delimited block.

    @Test
    fun alUlaIsFoundTypedWithOrWithoutItsBacktickInEnglishAndUrdu() = runTest {
        for (languageTag in listOf("en", "ur-PK", "fa-IR", "hi-IN")) {
            for (query in listOf("al ula", "alula", "Al-\u0060Ula", "al\u0060ula", "al\u00B4ula", "al\u02BFula")) {
                assertTrue(AL_ULA in ids(languageTag, query), "$languageTag $query")
            }
        }
    }

    @Test
    fun givatHananyaIsFoundTypedWithOrWithoutItsBacktick() = runTest {
        for (query in listOf("givat hananya", "Giv\u0060at Hananya")) {
            assertTrue(GIVAT_HANANYA in ids("en", query), query)
        }
    }

    @Test
    fun noFoldedEnglishNameKeepsABacktick() {
        val offenders = File(files(), "cities.csv").readLines().drop(1).filter { it.isNotBlank() }
            .map { it.split(",")[1] }.filter { '\u0060' in CityText.fold(it) }
        assertTrue(offenders.isEmpty(), "$offenders")
    }

    @Test
    fun stLouisIsFoundWithOrWithoutItsFullStop() = runTest {
        for ((query, id) in listOf(
            "st louis" to ST_LOUIS, "St. Louis" to ST_LOUIS, "st.louis" to ST_LOUIS,
            "sault ste marie" to SAULT_STE_MARIE, "sault ste. marie" to SAULT_STE_MARIE,
            "jose c paz" to JOSE_C_PAZ, "Jos\u00E9 C. Paz" to JOSE_C_PAZ,
        )) {
            assertTrue(id in ids("en", query), query)
        }
    }

    @Test
    fun noFoldedEnglishNameKeepsAFullStopAfterALetterOrADigit() {
        val offenders = File(files(), "cities.csv").readLines().drop(1).filter { it.isNotBlank() }
            .map { it.split(",")[1] }.filter { name ->
                val folded = CityText.fold(name)
                folded.indices.any { it > 0 && folded[it] == '.' && folded[it - 1].isLetterOrDigit() }
            }
        assertTrue(offenders.isEmpty(), "$offenders")
    }

    @Test
    fun bracketedAndSlashedNamesAreFoundByEachOfTheirParts() = runTest {
        for ((query, id) in listOf(
            "frankfurt oder" to FRANKFURT_ODER, "frankfurt (oder)" to FRANKFURT_ODER, "oder" to FRANKFURT_ODER,
            "halle saale" to HALLE_SAALE,
            "bienne" to BIEL_BIENNE, "biel bienne" to BIEL_BIENNE, "biel/bienne" to BIEL_BIENNE,
            "vitoria" to GASTEIZ,
        )) {
            assertTrue(id in ids("en", query), query)
        }
    }

    @Test
    fun noFoldedEnglishNameKeepsABracketOrASlash() {
        val offenders = File(files(), "cities.csv").readLines().drop(1).filter { it.isNotBlank() }
            .map { it.split(",")[1] }.filter { name -> CityText.fold(name).any { it == '(' || it == ')' || it == '/' } }
        assertTrue(offenders.isEmpty(), "$offenders")
    }

    // WP70 (Urdu city names), a delimited block.

    /**
     * [name] as a person may type its he's: every one the plain he, the do-chashmi he or an Arabic keyboard's, and its last
     * letter, when it is one, with a hamza, as Urdu's round taa or as Arabic's.
     */
    private fun heVariants(name: String): List<String> {
        fun written(he: Char) = name.map { if (it in HES) he else it }.joinToString("")
        val throughout = listOf('\u06C1', '\u06BE', '\u0647').map { written(it) }
        val last = if (name.last() in HES) listOf('\u06C2', '\u06C3', '\u0629').map { name.dropLast(1) + it } else emptyList()
        return throughout + last
    }

    @Test
    fun lahoreIsTheFirstCityFoundForItsNameWhicheverHeIsTyped() = runTest {
        for (query in listOf("\u0644\u0627\u06C1\u0648\u0631", "\u0644\u0627\u0647\u0648\u0631", "\u0644\u0627\u06BE\u0648\u0631")) {
            assertEquals(LAHORE, ids("ur-PK", query).firstOrNull(), "U+${query[2].code.toString(16)}")
        }
    }

    @Test
    fun everyUrduNameIsFoundAsWrittenWhicheverHeIsTyped() {
        // Over the whole list: a name typed with another he folds to what the written name folds to, so it finds the same.
        val names = File(files(), "city-names-ur.csv").readLines().drop(1).filter { it.isNotBlank() }.map { it.substringAfter(',') }
        assertTrue(names.count { name -> name.any { it in HES } } > 1_000, "the he's this test is about")
        val missed = names.filter { name -> heVariants(name).any { CityText.fold(it, "ur") != CityText.fold(name, "ur") } }
        assertEquals(emptyList(), missed)
    }

    /**
     * The 100 largest cities of Pakistan in the list and the 50 largest of India, each by one usual name as an Urdu keyboard
     * types it, not as the list happens to write it: Multan without its pesh, Hyderabad in one word and without its state.
     * One name each: the list has a single spelling for a city, so another that people also type finds nothing (چنئی for
     * Chennai, کلکتہ for Kolkata, دلی for Delhi, لکھنو for Lucknow).
     */
    @Test
    fun theLargestCitiesOfPakistanAndIndiaAreFoundByTheirUsualUrduNames() = runTest {
        for ((country, size, typed) in listOf(Triple("PK", 100, PAKISTAN), Triple("IN", 50, INDIA))) {
            assertTrue(typed.size > size * 4 / 5, "$country: ${typed.size}")
            val largest = File(files(), "cities.csv").readLines().drop(1).map { it.split(',') }
                .filter { it.size > 4 && it[4] == country }.take(size).map { it[0].toInt() }
            assertEquals(emptyList(), largest.filter { it !in typed && it !in WITHOUT_A_SETTLED_URDU_NAME }, "$country, to be named")
            val missed = typed.filter { (id, name) -> (heVariants(name) + name).any { id !in ids("ur-PK", it) } }
            assertEquals(emptyMap(), missed, country)
        }
    }

    @Test
    fun theSpellingsTheListHeldBeforeStillFindTheirCities() = runTest {
        // As GeoNames had them: with the do-chashmi he for the plain one, on an Arabic keyboard, with a taa marbuta, or with
        // a zero-width non-joiner.
        for ((query, id) in listOf(
            "لاھور" to LAHORE, "خرمشھر" to KHORRAMSHAHR, "جوھر بھرو" to JOHOR_BAHRU, "ابھا" to ABHA, "سوائی مادہوپور" to SAWAI_MADHOPUR,
            "پتوكى" to PATTOKI, "كندياں" to KUNDIAN, "وهران" to ORAN, "تيزي وزو" to TIZI_OUZOU, "أم البواقي" to OUM_EL_BOUAGHI,
            "حماة" to HAMA, "الحسكة" to AL_HASAKAH, "جونیا\u200Cؤ" to JUNEAU,
        )) {
            assertTrue(id in ids("ur-PK", query), query)
        }
    }

    @Test
    fun theWordForBahawalpurFindsBahawalpurAndNotBahawalnagar() = runTest {
        // GeoNames gave Bahawalnagar the name of Bahawalpur, 166 km away, and Bahawalpur none.
        assertEquals(listOf(BAHAWALPUR), ids("ur-PK", "بہاولپور"))
        assertEquals(listOf(BAHAWALNAGAR), ids("ur-PK", "بہاولنگر"))
    }

    @Test
    fun theWordForSahiwalFindsTheCityAndNotItsNamesake() = runTest {
        // Punjab has a second Sahiwal, 163 km away, which the list puts before the city. Two rows reading ساہیوال, Punjab,
        // could not be told apart, and the first would give the other place's prayer times: only the city has the name.
        assertEquals(listOf(SAHIWAL), ids("ur-PK", "ساہیوال"))
        assertEquals(listOf(SAHIWAL_NAMESAKE, SAHIWAL), ids("en", "sahiwal"))
    }

    // WP72 (Urdu city names: the older faults, and Pakistan's own cities), a delimited block.

    @Test
    fun theWordForMirpurFindsMirpurInKashmirBeforeMirpurKhasInSindh() = runTest {
        // Mirpur, the home town of many of Britain's Pakistani families, was «نیا میرپر شہر»: the word found Sindh's alone, 964
        // km away.
        val found = ids("ur-PK", "میرپور")
        assertEquals(MIRPUR_KASHMIR, found.firstOrNull(), "$found")
        assertTrue(MIRPUR_KHAS in found, "$found")
        assertEquals(MIRPUR_KHAS, ids("ur-PK", "میرپور خاص").firstOrNull())
    }

    @Test
    fun aWordThatIsAnotherPlacesNameNoLongerFindsTheseCities() = runTest {
        // Bhuj had Bhojpur's name; Constantine and Constanta both had Constantinople's; Jaora read as "a pair", Phek as
        // "throw", El Mirage as the Prophet's Ascension, Marib as "Arabicised", Mount Isa as the Prophet Jesus's and
        // Saint-Avertin as "women".
        for ((word, wrong, right) in listOf(
            Triple("بھوجپور", BHUJ, "بھج"),
            Triple("قسطنطینہ", CONSTANTINE, "قسنطینہ"),
            Triple("قسطنطینہ", CONSTANTA, "کونستانتسا"),
            Triple("جوڑا", JAORA, "جاورہ"),
            Triple("پھینک", PHEK, "فیک"),
            Triple("معراج", EL_MIRAGE, "ایل میراج"),
            Triple("معرب", MARIB, "مأرب"),
            Triple("عیسیٰ", MOUNT_ISA, "ماؤنٹ ایسا"),
            Triple("عورتیں", SAINT_AVERTIN, "سینٹ-اویرتیں"),
        )) {
            assertTrue(wrong !in ids("ur-PK", word), word)
            assertTrue(wrong in ids("ur-PK", right), right)
        }
    }

    @Test
    fun aCityWithAnArabicOrPersianNameIsFoundByItsOwnLetters() = runTest {
        // Each was written from the English, with another letter of the same sound, so the name on the city's own signs found
        // nothing: Ajman, Hawalli, Tartus, Al Bahah, Kenitra, Termez, Mehtarlam, Hisar.
        for ((id, name) in listOf(
            292932 to "عجمان", 285629 to "حولی", 163345 to "طرطوس", 109953 to "الباحہ", 2544571 to "قنیطرہ", 1215957 to "ترمذ",
            1133574 to "مہترلام", 1270022 to "حصار",
        )) {
            assertTrue(id in ids("ur-PK", name), name)
        }
        // And from an Arabic keyboard, with its yeh and its heh.
        assertTrue(285629 in ids("ur-PK", "حولي"))
    }

    @Test
    fun theWordForRaniganjFindsTheTownInWestBengalToo() = runTest {
        // India has two, 1,132 km apart: the coal town in West Bengal, which people mean, and a quarter of Secunderabad, which
        // the list puts first. While the quarter alone had the name, the word led only there, where Dhuhr is 35 minutes later.
        // Both rows come, as under the English name, each with its state beside it.
        assertEquals(listOf(RANIGANJ_TELANGANA, RANIGANJ_WEST_BENGAL), ids("en", "raniganj"))
        assertEquals(listOf(RANIGANJ_TELANGANA, RANIGANJ_WEST_BENGAL), ids("ur-PK", "رانی گنج"))
        assertEquals(listOf("Telangana", "West Bengal"), repo.search("رانی گنج").map { it.region })
    }

    @Test
    fun aTownOfPakistanIsFoundByItsOwnName() = runTest {
        // Below the hundredth: the last of the list among them (Sarai Sidhu), and the towns of Azad Kashmir and Gilgit-Baltistan.
        for ((id, name) in listOf(
            1166062 to "سرائے سدھو", 1170951 to "مانسہرہ", 1177107 to "ہری پور", 1164216 to "صوابی", 1181439 to "چارسدہ",
            1174653 to "کشمور", 1162105 to "ژوب", 1172339 to "لکی مروت", 1183992 to "باغ", 1182637 to "بھمبر", 1168544 to "پلندری",
            11467709 to "چکسواری", 1386329 to "اسلام گڑھ", 1176470 to "جگلوٹ",
        )) {
            assertTrue(id in ids("ur-PK", name), name)
        }
    }

    private companion object {
        const val NO_MATCH = 4

        const val GEORGE_TOWN_PENANG = 1735106
        const val GEORGETOWN_GUYANA = 3378644
        const val GAZIANTEP = 314830
        const val YORK = 2633352
        const val NEW_YORK_CITY = 5128581
        const val KUALA_LUMPUR = 1735161
        const val CAPE_TOWN = 3369157
        const val SANJO = 1852984
        const val TOWNSVILLE = 2146142
        const val ST_LOUIS = 4407066
        const val SAULT_STE_MARIE = 6141439
        const val JOSE_C_PAZ = 12076997
        const val FRANKFURT_ODER = 2925535
        const val HALLE_SAALE = 2911522
        const val BIEL_BIENNE = 2661513
        const val GASTEIZ = 3104499
        const val AL_ULA = 108841
        const val GIVAT_HANANYA = 281187
        const val CAIRO = 360630
        const val SHIRAZ = 115019
        const val KABUL = 1138958
        const val KHORRAMABAD = 127349
        const val BAGHDAD = 98182
        const val BENGHAZI = 88319
        const val LAHORE = 1172451
        const val KHORRAMSHAHR = 127319
        const val JOHOR_BAHRU = 1732752
        const val ABHA = 110690
        const val SAWAI_MADHOPUR = 1256949
        const val PATTOKI = 1168226
        const val KUNDIAN = 1172682
        const val ORAN = 2485926
        const val TIZI_OUZOU = 2475744
        const val OUM_EL_BOUAGHI = 2484620
        const val HAMA = 170017
        const val AL_HASAKAH = 173811
        const val JUNEAU = 5554072
        const val BAHAWALPUR = 1183880
        const val BAHAWALNAGAR = 1183883
        const val SAHIWAL = 1166548
        const val SAHIWAL_NAMESAKE = 1166547
        const val MIRPUR_KASHMIR = 1169027
        const val MIRPUR_KHAS = 1170295
        const val BHUJ = 1275812
        const val CONSTANTINE = 2501152
        const val CONSTANTA = 680963
        const val JAORA = 1269217
        const val PHEK = 1259784
        const val EL_MIRAGE = 5293996
        const val MARIB = 72968
        const val MOUNT_ISA = 2065594
        const val SAINT_AVERTIN = 2981512
        const val RANIGANJ_TELANGANA = 10524295
        const val RANIGANJ_WEST_BENGAL = 1258470

        /** The plain he, the do-chashmi he, the plain he with a hamza and the round taa: every he an Urdu name holds. */
        const val HES = "\u06C1\u06BE\u06C2\u06C3"

        /** Pakistan's largest cities in the list, each by the name an Urdu keyboard types for it. */
        val PAKISTAN = mapOf(
            1172451 to "لاہور",
            1174872 to "کراچی",
            1168197 to "پشاور",
            1179400 to "فیصل آباد",
            1166993 to "راولپنڈی",
            1177662 to "گوجرانوالہ",
            1169825 to "ملتان",
            1176734 to "حیدرآباد",
            1167528 to "کوئٹہ",
            1183460 to "بنوں",
            1166000 to "سرگودھا",
            1164909 to "سیالکوٹ",
            1183880 to "بہاولپور",
            1184370 to "عارف والا",
            1180281 to "ڈیرہ اسماعیل خان",
            1169607 to "مظفر آباد",
            1183105 to "بٹگرام",
            1180942 to "چونیاں",
            1175892 to "جھنگ",
            1176615 to "اسلام آباد",
            1165221 to "شیخوپورہ",
            1177654 to "گجرات",
            1164408 to "سکھر",
            1166548 to "ساہیوال",
            1168718 to "اوکاڑہ",
            1167460 to "رحیم یار خان",
            1174625 to "قصور",
            1176358 to "جلال پور پیر والا",
            1180289 to "ڈیرہ غازی خان",
            1168021 to "پنڈی بھٹیاں",
            1163964 to "ٹنڈو باگو",
            1163965 to "ٹنڈو الہ یار",
            11785389 to "واہ کینٹ",
            1175748 to "چک جھمرہ",
            1182682 to "بھوانہ",
            1172128 to "لاڑکانہ",
            1169116 to "نواب شاہ",
            1182092 to "بورے والا",
            1170395 to "مینگورہ",
            1164776 to "سنجھورو",
            1177384 to "حافظ آباد",
            1181096 to "چنیوٹ",
            1170880 to "مردان",
            1175088 to "کامونکی",
            1185056 to "ایبٹ آباد",
            1166652 to "صادق آباد",
            1170295 to "میرپور خاص",
            1164709 to "سکردو",
            1171305 to "ملیر کینٹ",
            1169692 to "مریدکے",
            1165569 to "شاہکوٹ",
            1183883 to "بہاولنگر",
            1172657 to "کنری",
            1169605 to "مظفر گڑھ",
            1179837 to "ڈگری",
            1176515 to "جیکب آباد",
            1173664 to "خضدار",
            1178338 to "گلگت",
            1178231 to "گوجرہ",
            1165108 to "شکار پور",
            1180809 to "دادو",
            1164045 to "تلہار",
            1167648 to "قادرپور راں",
            1180752 to "داجل",
            1184845 to "احمد پور شرقیہ",
            12524485 to "حب",
            8986037 to "دھیر کوٹ",
            1174376 to "گڑھی خیرو",
            1162004 to "خیرپور",
            1175864 to "جہلم",
            1163967 to "ٹنڈو آدم",
            1177042 to "حاصل پور",
            1175156 to "کمالیہ",
            1176241 to "جامپور",
            1162456 to "وزیر آباد",
            1173491 to "کوہاٹ",
            1172035 to "لیہ",
            1164970 to "شجاع آباد",
            1179406 to "ایمن آباد",
            1176106 to "جڑانوالہ",
            1163198 to "تورڈھیر",
            1181073 to "چشتیاں",
            1177073 to "ہارون آباد",
            1176368 to "جلال پور جٹاں",
            1162959 to "عمرکوٹ",
            1171965 to "لودھراں",
            1170013 to "مورو",
            1174167 to "خان پور",
            1184249 to "اٹک",
            1170989 to "مانجھند",
            1170486 to "میاں چنوں",
            1182815 to "بھکر",
            1169278 to "نارووال",
            1181611 to "چمن",
            1169372 to "ننکانہ صاحب",
            1171123 to "منڈی بہاؤالدین",
            1170425 to "میانوالی",
        )

        /** India's, the same way. */
        val INDIA = mapOf(
            1275339 to "ممبئی",
            1273294 to "دہلی",
            1277333 to "بنگلور",
            1269843 to "حیدرآباد",
            1279233 to "احمد آباد",
            1264527 to "چینائی",
            1275004 to "کولکاتہ",
            1255364 to "سورت",
            1259229 to "پونے",
            1269515 to "جے پور",
            1267995 to "کانپور",
            6619347 to "نوی ممبئی",
            1264733 to "لکھنؤ",
            1262180 to "ناگپور",
            1273865 to "کویمبٹور",
            1269743 to "اندور",
            1254661 to "تھانے",
            1253573 to "وڈودرا",
            1275841 to "بھوپال",
            7626690 to "پمپری چنچواڑ",
            1260086 to "پٹنہ",
            1264728 to "لدھیانہ",
            1261731 to "ناسک",
            1264521 to "مدورائی",
            1254361 to "ترونلویلی",
            1279259 to "آگرہ",
            1271951 to "فرید آباد",
            1258847 to "راجکوٹ",
            1262111 to "نجف گڑھ",
            1269300 to "جمشیدپور",
            1259652 to "پمپری",
            1268295 to "کلیان",
            1272423 to "ڈومبیولی",
            1263214 to "میرٹھ",
            1253133 to "ویرار",
            1255634 to "سری نگر",
            1271308 to "غازی آباد",
            1272979 to "دھنباد",
            1278149 to "اورنگ آباد",
            1253405 to "وارانسی",
            1278710 to "امرتسر",
            1253184 to "وجئے واڑہ",
            1258526 to "رانچی",
            1269633 to "جبل پور",
            1278994 to "الہ آباد",
            1253102 to "وشاکھاپٹنم",
            1268865 to "جودھ پور",
            1261162 to "نبرنگپور",
        )

        /** Among those largest, with no Urdu name in the list, each for its reason. */
        val WITHOUT_A_SETTLED_URDU_NAME = setOf(
            SAHIWAL_NAMESAKE, // the city has the name: theWordForSahiwalFindsTheCityAndNotItsNamesake
            1332083, // a second Bahawalnagar, by Pakpattan, and 11250625 a second Arifwala, in Balochistan: neither is there
            11250625,
            1258393, // Rasapudipalem, 12165956 Kallakurichi: no Urdu spelling to go by
            12165956,
        )

        /** Queries whose matches span the tiers, in the bundle's scripts; "san jo" has more than the default 30. */
        val SPANNING = listOf(
            "en" to "sanjo",
            "en" to "san jo",
            "en" to "town",
            "en" to "santa",
            "en" to "york",
            "id-ID" to "new york",
            "id-ID" to "kota",
            "ar-LY" to "تاون",
            "ar-LY" to "سان",
            "fr-FR" to "saint",
            "tr-TR" to "kent",
            // A city whose local name starts with the query while its English one has it only as a later word.
            "fr-FR" to "novgorod",
            "tr-TR" to "kut",
            // Persian and Hindi, folded as the translation search folds them: a first word and a later one.
            "fa-IR" to "\u0634\u0647\u0631",
            "hi-IN" to "\u0938\u0948\u0928",
            "hi-IN" to "\u0928\u0917\u0930",
            // Urdu, its he's read as one: «پور» starts Port Said's name and ends Jaipur's, and «شہر» typed with an Arabic he.
            "ur-PK" to "\u067E\u0648\u0631",
            "ur-PK" to "\u0634\u0647\u0631",
        )
    }
}
