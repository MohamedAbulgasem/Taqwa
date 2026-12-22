package world.taqwa.app.city

import kotlinx.coroutines.test.runTest
import java.io.File
import java.text.Normalizer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Guards the nine bundled `city-names-<lang>.csv` files against `cities.csv` itself (design spec
 * §7): every translated name must join onto a city that is actually in the bundle, no id may
 * appear twice, and the handful of cities the design was argued over must resolve to the names
 * it quotes. The Persian, Hindi and Malay files come from Wikidata's labels (`tools/build-city-db.py`,
 * `WIKIDATA_LANGS`), the other six from GeoNames' alternate names.
 *
 * Lives in `androidHostTest` — the module's JVM unit test source set, run by
 * `:shared:testAndroidHostTest` — because it reads the real resource files. Compose resources are
 * not on a plain JVM unit test's classpath, so it reads them from the file system relative to the
 * module, exactly as [world.taqwa.app.quran.QuranRepositoryDbTest] reads the bundled `quran.db`.
 */
class CityNamesBundleTest {

    private val languages = listOf("ar", "id", "ur", "bn", "tr", "fr", "fa", "hi", "ms")

    private fun resource(name: String): File {
        val moduleRelative = File("src/commonMain/composeResources/files/$name")
        if (moduleRelative.exists()) return moduleRelative
        val rootRelative = File("shared/src/commonMain/composeResources/files/$name")
        if (rootRelative.exists()) return rootRelative
        error("$name not found at either ${moduleRelative.absolutePath} or ${rootRelative.absolutePath}")
    }

    /** `id,name` — the name may itself contain an Arabic comma (U+060C), so split on the first only. */
    private fun namePairs(language: String): List<Pair<Int, String>> =
        resource("city-names-$language.csv").readText().lineSequence()
            .drop(1)
            .filter { it.isNotBlank() }
            .map { line ->
                val comma = line.indexOf(',')
                assertTrue(comma > 0, "malformed line in city-names-$language.csv: $line")
                val id = line.substring(0, comma).toIntOrNull()
                assertTrue(id != null, "non-numeric id in city-names-$language.csv: $line")
                id!! to line.substring(comma + 1)
            }
            .toList()

    private val cityIds: Set<Int> by lazy {
        resource("cities.csv").readText().lineSequence()
            .drop(1)
            .filter { it.isNotBlank() }
            .map { it.substringBefore(',').toInt() }
            .toSet()
    }

    private val englishNames: List<String> by lazy {
        resource("cities.csv").readText().lineSequence()
            .drop(1)
            .filter { it.isNotBlank() }
            .map { it.split(",")[1] }
            .toList()
    }

    private fun repository() = CityRepository(
        loadCsv = { resource("cities.csv").readText() },
        loadNames = { language -> resource("city-names-$language.csv").readText() },
    )

    @Test
    fun citiesCsvLeadsWithNumericIdsAndHasNoDuplicates() {
        val ids = resource("cities.csv").readText().lineSequence()
            .drop(1).filter { it.isNotBlank() }
            .map { it.substringBefore(',').toInt() }
            .toList()
        assertTrue(ids.size > 30_000, "the bundle should still hold the full cities15000 extract, got ${ids.size}")
        assertEquals(ids.size, ids.toSet().size, "cities.csv has duplicate ids")
    }

    @Test
    fun everyTranslatedNameJoinsOntoACityInTheBundle() {
        for (language in languages) {
            val pairs = namePairs(language)
            assertTrue(pairs.isNotEmpty(), "city-names-$language.csv is empty")
            val orphans = pairs.map { it.first }.filterNot { it in cityIds }
            assertTrue(orphans.isEmpty(), "city-names-$language.csv has ids not in cities.csv: ${orphans.take(5)}")
        }
    }

    @Test
    fun noNameFileRepeatsAnId() {
        for (language in languages) {
            val ids = namePairs(language).map { it.first }
            assertEquals(ids.size, ids.toSet().size, "city-names-$language.csv has duplicate ids")
        }
    }

    @Test
    fun noTranslatedNameIsBlank() {
        for (language in languages) {
            val blanks = namePairs(language).filter { it.second.isBlank() }
            assertTrue(blanks.isEmpty(), "city-names-$language.csv has blank names: ${blanks.take(5)}")
        }
    }

    @Test
    fun theCitiesTheDesignArguesOverResolveToTheirExpectedNames() = runTest {
        val expected = mapOf(
            "ar" to mapOf(
                3369157 to "كيب تاون",
                2643743 to "لندن",
                2210247 to "طرابلس",
                745044 to "اسطنبول",
                1642911 to "جاكارتا",
            ),
            "tr" to mapOf(2643743 to "Londra", 2210247 to "Trablus", 745044 to "İstanbul"),
            "fr" to mapOf(3369157 to "Le Cap", 2643743 to "Londres", 2210247 to "Tripoli"),
            "bn" to mapOf(745044 to "ইস্তাম্বুল", 1642911 to "জাকার্তা"),
            "id" to mapOf(1642911 to "Jakarta", 745044 to "Istanbul"),
            "ms" to mapOf(360630 to "Kaherah", 361058 to "Iskandariah", 1880252 to "Singapura"),
        )
        for ((language, names) in expected) {
            val file = namePairs(language).toMap()
            for ((id, name) in names) {
                assertEquals(name, file[id], "city-names-$language.csv, id $id")
            }
        }
    }

    /**
     * The names `tools/build-city-db.py` writes over GeoNames' own (its `NAME_FIXES`), each checked on
     * 25 Nov 2026 against the language's Wikidata label and Wikipedia title: GeoNames had an Ottoman form,
     * a misspelling, the English name, a name in Latin letters in an Arabic, Urdu or Bengali file, the
     * country's name for its capital, a district's or province's name (Sharjah's emirate, Yogyakarta's
     * special region, Indonesia's "Kota" for its cities), a name without its article or with a mark on every
     * letter, a state or country after the city's name, or no name at all. The site titles its city pages
     * with these names, city then country, and its indexes name other cities by them, so a rebuild that
     * lost the table would title Algiers' Arabic page with the country's name twice. Its Persian and Hindi
     * entries (5 Dec 2026) win over the Wikidata label those two files are built from: the website's names for
     * its 73 cities, which are the fawiki or hiwiki title or the label less a qualifier, and Dushanbe's. Its later Urdu
     * entries (22 Dec 2026) were decided by how Urdu writes the name, with nothing looked up; two of them, Orhei and
     * Bhainsdehi, were put right the same day against Wikipedia's title and the app's other languages.
     */
    @Test
    fun theNamesFixedOverGeoNamesStayFixed() {
        val expected = mapOf(
            "ar" to mapOf(
                89055 to "البيضاء",
                89570 to "زاخو",
                90026 to "طوز خورماتو",
                95788 to "هيت",
                101554 to "تاروت",
                107304 to "بريدة",
                109223 to "المدينة المنورة",
                110250 to "عفيف",
                163915 to "صوران",
                165060 to "صافيتا",
                172082 to "أعزاز",
                248299 to "ماحص",
                250090 to "الزرقاء",
                267008 to "صور",
                281715 to "صوريف",
                286245 to "صور",
                286282 to "صحار",
                287830 to "عبري",
                292672 to "الشارقة",
                293253 to "يافا",
                314830 to "غازي عنتاب",
                347236 to "طوخ",
                357039 to "فايد",
                359678 to "الطور",
                359796 to "السويس",
                360761 to "المنصورة",
                932035 to "تياتيانينغ",
                1622786 to "ماكاسار",
                1655078 to "موانج إكساي",
                1655123 to "فونسافان",
                1735106 to "جورج تاون",
                2210554 to "سرت",
                2219905 to "الخمس",
                2464470 to "تونس العاصمة",
                2507480 to "الجزائر العاصمة",
                2538475 to "الرباط",
                3353383 to "روندو",
                6167865 to "تورنتو",
            ),
            "bn" to mapOf(
                250090 to "জারকা",
                306571 to "কোনিয়া",
                347497 to "তান্তা",
                358619 to "সাইদ বন্দর",
                359783 to "আসিউত",
                359792 to "আসওয়ান",
                359796 to "সুয়েজ",
                360502 to "লাক্সর",
                360761 to "মনসুরা",
                360995 to "গিজা",
                1007311 to "ডারবান",
                1185092 to "ঠাকুরগাঁও",
                1185095 to "টেকনাফ",
                1185141 to "পঞ্চগড়",
                1185148 to "পটিয়া",
                1185149 to "পার্বতীপুর",
                1185160 to "নাগেশ্বরী",
                1185167 to "মোড়লগঞ্জ",
                1185173 to "মঠবাড়িয়া",
                1185181 to "লালমনিরহাট",
                1185191 to "কুষ্টিয়া",
                1185199 to "কালিগঞ্জ",
                1185204 to "ঝিকরগাছা",
                1185206 to "জয়পুরহাট",
                1185239 to "শরণখোলা",
                1185247 to "চিলমারী",
                1185251 to "লালমোহন",
                1185260 to "অভয়নগর",
                1185262 to "ভেড়ামারা",
                1185270 to "বান্দরবান",
                1185272 to "কালিয়া",
                1189638 to "রাউজান",
                1203878 to "দোহাজারী",
                1210565 to "বোরহানউদ্দিন",
                1214520 to "মেদান",
                1215502 to "বান্দা আচেহ",
                1275004 to "কলকাতা",
                1336133 to "সাতকানিয়া",
                1336134 to "কক্সবাজার",
                1336135 to "খুলনা",
                1336139 to "রাঙ্গামাটি",
                1336140 to "যশোর",
                1337240 to "চাঁপাইনবাবগঞ্জ",
                1462681 to "মানিকছড়ি",
                1477498 to "ভান্ডারিয়া",
                1621177 to "যোগ্যকার্তা",
                1622786 to "মাকাসার",
                1625822 to "সুরাবায়া",
                1627896 to "সেমারাং",
                1633070 to "পালেমবাং",
                1650357 to "বানদুং",
                1880252 to "সিঙ্গাপুর",
                2464470 to "তিউনিস",
                2803138 to "আন্টভের্প",
                3143244 to "অসলো",
                6075357 to "মিসিসগা",
                6167865 to "টরন্টো",
                7483813 to "নাটোর",
            ),
            "fa" to mapOf(
                250090 to "زرقا",
                292223 to "دبی",
                314830 to "غازی آنتپ",
                1215502 to "باندا آچه",
                1221874 to "دوشنبه",
                1622786 to "ماکاسار",
                1633070 to "پالمبانگ",
                1650357 to "باندونگ",
                1735106 to "جرج تاون",
                1880252 to "سنگاپور",
                2530335 to "طنجه",
                2800866 to "بروکسل",
                2803138 to "آنتورپ",
            ),
            "fr" to mapOf(
                359783 to "Assiout",
                1736376 to "Kota Bharu",
            ),
            "hi" to mapOf(
                101628 to "तबुक",
                107304 to "बुरैदाह",
                316541 to "दियारबाकिर",
                360761 to "मंसूरा",
                993800 to "जोहान्सबर्ग",
                1007311 to "डरबन",
                1214520 to "मेदान",
                1221874 to "दुशान्बे",
                1622786 to "मकास्सर",
                1650357 to "बानदुंग",
                1820906 to "बंदर सेरी बेगवान",
                1880252 to "सिंगापुर",
                2530335 to "टैंजियर",
                2542997 to "मराकेश",
                2800866 to "ब्रुसेल्स",
                3369157 to "केपटाउन",
                6167865 to "टोरोंटो",
            ),
            "id" to mapOf(
                359783 to "Asyut",
                1214520 to "Medan",
                1215502 to "Banda Aceh",
                1621177 to "Yogyakarta",
                1622786 to "Makassar",
                1625822 to "Surabaya",
                1627896 to "Semarang",
                1633070 to "Palembang",
                1650357 to "Bandung",
                1735106 to "George Town",
                1880252 to "Singapura",
                2800866 to "Brussel",
            ),
            "tr" to mapOf(
                107304 to "Büreyde",
                250090 to "Zerka",
                359783 to "Asyut",
                360995 to "Gize",
                1642911 to "Cakarta",
                1880252 to "Singapur",
                2467454 to "Sefakus",
                2553604 to "Kazablanka",
                2561668 to "Agadir",
                2803138 to "Anvers",
            ),
            "ur" to mapOf(
                101628 to "تبوک",
                223817 to "جبوتی شہر",
                250090 to "زرقاء",
                286245 to "صور",
                286621 to "صلالہ",
                347497 to "طنطا",
                358619 to "پورٹ سعید",
                359783 to "اسیوط",
                360761 to "منصورہ",
                360995 to "جیزہ",
                932035 to "تئیاتئیانگ",
                1214520 to "مدان",
                1215502 to "باندا آچے",
                1273294 to "دہلی",
                1621177 to "یوگیاکارتا",
                1622786 to "ماکاسار",
                1625822 to "سورابایا",
                1627896 to "سیمارانگ",
                1735106 to "جارج ٹاؤن",
                1880252 to "سنگاپور",
                2210247 to "طرابلس",
                2219905 to "خمس",
                2530335 to "طنجہ",
                2800866 to "برسلز",
                2803138 to "اینٹورپن",
                4180439 to "اٹلانٹا",
                4560349 to "فلاڈیلفیا",
                4990510 to "ڈئربورن",
                110690 to "ابہا",
                148942 to "وواوا",
                170017 to "حماہ",
                173334 to "القنیطرہ",
                173811 to "الحسکہ",
                617638 to "اورہی",
                1162959 to "عمرکوٹ",
                1163965 to "ٹنڈو الہ یار",
                1166652 to "صادق آباد",
                1168718 to "اوکاڑہ",
                1169116 to "نواب شاہ",
                1172128 to "لاڑکانہ",
                1174625 to "قصور",
                1175088 to "کامونکی",
                1175748 to "چک جھمرہ",
                1177384 to "حافظ آباد",
                1180281 to "ڈیرہ اسماعیل خان",
                1182092 to "بورے والا",
                1182122 to "بونی",
                1183105 to "بٹگرام",
                1183880 to "بہاولپور",
                1183883 to "بہاولنگر",
                1184370 to "عارف والا",
                1185056 to "ایبٹ آباد",
                1253133 to "ویرار",
                1253573 to "وڈودرا",
                1255364 to "سورت",
                1256828 to "سیوندھا",
                1256854 to "سیندھوا",
                1256949 to "سوائی مادھوپور",
                1258847 to "راجکوٹ",
                1264728 to "لدھیانہ",
                1267995 to "کانپور",
                1268295 to "کلیان",
                1271951 to "فرید آباد",
                1272423 to "ڈومبیولی",
                1276265 to "بھینسدیہی",
                2212775 to "سبہا",
                2477461 to "تبسہ",
                2479536 to "سکیکدہ",
                2485801 to "ورقلہ",
                2486690 to "المسیلہ",
                2491889 to "خنشلہ",
                5554072 to "جونیاؤ",
                11785389 to "واہ کینٹ",
            ),
        )
        for ((language, names) in expected) {
            val file = namePairs(language).toMap()
            for ((id, name) in names) {
                assertEquals(name, file[id], "city-names-$language.csv, id $id")
            }
        }
    }

    /**
     * Thirty well-known cities in each, hand-checked on 5 Dec 2026 against the item's Wikidata label and its fawiki
     * or hiwiki title: each name is the title, or the label where the title adds a qualifier or spells the name
     * another accepted way (Kathmandu, Cairo), and Dushanbe's is its own item's label (NAME_FIXES).
     */
    @Test
    fun theHandCheckedPersianAndHindiNamesStay() {
        val expected = mapOf(
            "fa" to mapOf(
                112931 to "تهران", // Tehran
                124665 to "مشهد", // Mashhad
                418863 to "اصفهان", // Isfahan
                115019 to "شیراز", // Shiraz
                113646 to "تبریز", // Tabriz
                128747 to "کرج", // Karaj
                119208 to "قم", // Qom
                144448 to "اهواز", // Ahvaz
                1138958 to "کابل", // Kabul
                1140026 to "هرات", // Herat
                1133616 to "مزار شریف", // Mazār-e Sharīf
                1221874 to "دوشنبه", // Dushanbe
                98182 to "بغداد", // Baghdad
                98860 to "نجف", // Najaf
                94824 to "کربلا", // Karbala
                104515 to "مکه", // Makkah
                109223 to "مدینه", // Madinah
                108410 to "ریاض", // Riyadh
                360630 to "قاهره", // Cairo
                745044 to "استانبول", // Istanbul
                323786 to "آنکارا", // Ankara
                170654 to "دمشق", // Damascus
                2643743 to "لندن", // London
                2988507 to "پاریس", // Paris
                524901 to "مسکو", // Moscow
                5128581 to "نیویورک", // New York City
                1273294 to "دهلی", // Delhi
                1174872 to "کراچی", // Karachi
                1172451 to "لاهور", // Lahore
                1816670 to "پکن", // Beijing
            ),
            "hi" to mapOf(
                1273294 to "दिल्ली", // Delhi
                1275339 to "मुम्बई", // Mumbai
                1275004 to "कोलकाता", // Kolkata
                1264527 to "चेन्नई", // Chennai
                1277333 to "बेंगलुरु", // Bengaluru
                1269843 to "हैदराबाद", // Hyderabad
                1279233 to "अहमदाबाद", // Ahmedabad
                1259229 to "पुणे", // Pune
                1264733 to "लखनऊ", // Lucknow
                1269515 to "जयपुर", // Jaipur
                1267995 to "कानपुर", // Kanpur
                1260086 to "पटना", // Patna
                1275841 to "भोपाल", // Bhopal
                1279259 to "आगरा", // Agra
                1253405 to "वाराणसी", // Varanasi
                1255634 to "श्रीनगर", // Srinagar
                1174872 to "कराची", // Karachi
                1172451 to "लाहौर", // Lahore
                1185241 to "ढाका", // Dhaka
                1283240 to "काठमांडू", // Kathmandu
                104515 to "मक्का", // Makkah
                109223 to "मदीना", // Madinah
                292223 to "दुबई", // Dubai
                2643743 to "लंदन", // London
                5128581 to "न्यूयॉर्क नगर", // New York City
                2988507 to "पेरिस", // Paris
                524901 to "मास्को", // Moscow
                1816670 to "बीजिंग", // Beijing
                360630 to "क़ाहिरा", // Cairo
                745044 to "इस्तांबुल", // Istanbul
            ),
        )
        for ((language, names) in expected) {
            val file = namePairs(language).toMap()
            for ((id, name) in names) assertEquals(name, file[id], "city-names-$language.csv, id $id")
        }
    }

    /**
     * The second pass of 5 Dec 2026 over the Persian and Hindi names (`tools/build-city-db.py`): a label that adds a word
     * for city, town or port the city's name does not have (`PLACE_WORDS`) or gives two forms is not the name, and the
     * fawiki or hiwiki title is where it is bare; a name another city's label gave is corrected or dropped
     * (`NAME_FIXES`, `NAME_DROPS`); and a big city or capital whose GeoNames id's items give no name takes its own item's
     * (the snapshot's second match).
     */
    @Test
    fun theSecondPassNamesStay() {
        val expected = mapOf(
            "fa" to mapOf(
                1271987 to "اتاوه", // Etawah: fawiki's title; the label was Ottawa's name
                6094817 to "اتاوا", // Ottawa
                1271308 to "غازی‌آباد", // Ghaziabad: ghayn and the non-joiner
                292223 to "دبی", // Dubai: the label adds city
                139817 to "بوشهر", // Bushehr: the label adds port
                1275339 to "بمبئی", // Mumbai: the label gives two forms
                4990729 to "دیترویت", // Detroit: the label was Michigan
                3117735 to "مادرید", // Madrid: its own item (second match)
                1795565 to "شنژن", // Shenzhen: its own item (second match)
                1819729 to "هنگ کنگ", // Hong Kong: its own item (second match)
                587084 to "باکو", // Baku: its own item (second match)
                1814906 to "چونگ‌چینگ", // Chongqing: fawiki's title over the label
            ),
            "hi" to mapOf(
                3117735 to "मद्रिद", // Madrid: its own item; the GeoNames id's label was Madrid city
                1795565 to "शेन्झेन", // Shenzhen: its own item (second match)
                587084 to "बाकू", // Baku: its own item (second match)
                1185099 to "सिलहट", // Sylhet: hiwiki's title; the label added city corporation
                6690989 to "बेथनल ग्रीन", // Bethnal Green: the label named Globe Town
                1265964 to "कोतमा", // Kotma: the label named Bijuri
            ),
        )
        for ((language, names) in expected) {
            val file = namePairs(language).toMap()
            for ((id, name) in names) assertEquals(name, file[id], "city-names-$language.csv, id $id")
        }
        val none = listOf(
            "hi" to 128747, // Karaj: the label misreads it
            "hi" to 2036502, // Jilin: the label added city
            "hi" to 214481, // Kananga: the label named Mwene-Ditu
            "fa" to 1528249, // Manas: the label was its former name
            "hi" to 1528249, // Manas
            "hi" to 1566319, // Thai Nguyen: the label was Taiyuan's name
            "fa" to 41428, // Padegan-e Manjil: the label named a training centre
        )
        for ((language, id) in none) {
            assertTrue(namePairs(language).none { it.first == id }, "city-names-$language.csv should not name $id")
        }
    }

    /**
     * No Persian or Hindi name gives two forms (a slash or a hyphen between spaces), and none holds the word for city
     * on its own («شهر», «शहर») unless the city's English name, less its marks, holds it too (Sadr City,
     * Madīnat as Sādāt), as `PLACE_WORDS` keeps them; a city word inside one written word (Shahrekord, Bulandshahr)
     * is part of the name.
     */
    @Test
    fun persianAndHindiNamesCarryNoWordForCityTheirNameDoesNot() {
        val english = resource("cities.csv").readText().lineSequence().drop(1).filter { it.isNotBlank() }
            .associate { it.substringBefore(',').toInt() to it.split(",")[1] }
        val latin = listOf("city", "shahr", "shahar", "nagar", "town", "madinat")
        for ((language, word) in listOf("fa" to "شهر", "hi" to "शहर")) {
            val pairs = namePairs(language)
            val twoForms = pairs.filter { (_, name) -> '/' in name || " - " in name }
            assertTrue(twoForms.isEmpty(), "city-names-$language.csv: $twoForms")
            val withCity = pairs.filter { (id, name) ->
                val key = Normalizer.normalize(english.getValue(id), Normalizer.Form.NFD)
                    .replace(Regex("\\p{M}"), "").lowercase()
                word in name.split(' ') && latin.none { it in key }
            }
            assertTrue(withCity.isEmpty(), "city-names-$language.csv: $withCity")
        }
    }

    @Test
    fun arabicTripoliCarriesNoHarakat() {
        val tripoli = namePairs("ar").toMap().getValue(2210247)
        assertEquals("طرابلس", tripoli)
        assertEquals(tripoli, CityText.fold(tripoli), "the stored Arabic name should already be bare")
    }

    @Test
    fun theRealBundleSearchesInArabic() = runTest {
        val repo = repository()
        repo.setLanguage("ar-LY")

        val capeTown = repo.search("كيب").first { it.name == "Cape Town" }
        assertEquals("كيب تاون", capeTown.displayName)

        val tripoli = repo.search("طرابلس").first { it.countryCode == "LY" }
        assertEquals("Tripoli", tripoli.name)
        assertEquals("طرابلس", tripoli.displayName)

        // English keeps working under an Arabic interface, and shows the Arabic name.
        assertEquals("لندن", repo.search("london").first().displayName)
    }

    @Test
    fun theRealBundleFoldsTurkishAndFrenchNames() = runTest {
        val repo = repository()
        repo.setLanguage("tr-TR")
        assertEquals("İstanbul", repo.search("istanbul").first().displayName)

        repo.setLanguage("fr-FR")
        assertEquals("Le Cap", repo.search("le cap").first { it.name == "Cape Town" }.displayName)
        assertEquals("Londres", repo.search("londres").first().displayName)
    }

    /**
     * The regression guard for the whole class of bug the curated fold table was: if a bundled
     * English name still carries a letter no rule reaches, that city cannot be found by typing
     * its name on a plain keyboard. The curated map left 83 such letters in 4,559 places —
     * Thāne (1.8 M people), Ōta, Niš. Folding must leave nothing but ASCII and spaces behind.
     */
    @Test
    fun noBundledEnglishNameKeepsANonAsciiLetterAfterFolding() {
        val offenders = mutableMapOf<Char, String>()
        for (name in englishNames) {
            for (ch in CityText.fold(name)) {
                if (ch.code > 0x7F) offenders.putIfAbsent(ch, name)
            }
        }
        assertTrue(
            offenders.isEmpty(),
            "cities.csv names still fold to non-ASCII: " +
                offenders.entries.take(10).joinToString { (ch, name) ->
                    "'" + ch + "' (U+" + ch.code.toString(16).uppercase() + ") in " + name
                },
        )
    }

    /** The five names the amended §4 rules were written for, found by what a searcher types. */
    @Test
    fun theRealBundleFindsTheNamesTheCuratedFoldingMissed() = runTest {
        val repo = repository()
        assertEquals("Th\u0101ne", repo.search("thane").first().name)
        assertEquals("\u014Cta", repo.search("ota").first { it.countryCode == "JP" }.name)
        assertEquals("Ni\u0161", repo.search("nis").first { it.countryCode == "RS" }.name)
        assertEquals("Xi\u2019an", repo.search("xian").first { it.countryCode == "CN" }.name)
        assertTrue(
            repo.search("saint denis", limit = 200).any { it.name.startsWith("Saint-Denis") },
            "a hyphenated name must be reachable by typing a space",
        )
    }

    @Test
    fun anEnglishInterfaceShowsTheEnglishNames() = runTest {
        val repo = repository()
        assertEquals("London", repo.search("london").first().displayName)
        assertEquals("Cape Town", repo.search("cape town").first().displayName)
    }

    /**
     * The Persian names are in Persian letters, with the Persian yeh and keheh and never an Arabic keyboard's yeh, alef
     * maksura or kaf, and the Hindi ones in Devanagari; neither carries a qualifier (brackets, a comma, a slash) or is
     * the city's English name, as `tools/build-city-db.py` keeps them (`WIKIDATA_LANGS`).
     */
    @Test
    fun persianNamesAreInPersianLettersAndHindiNamesInDevanagari() {
        val persian = (0x0621..0x063A) + (0x0641..0x0648) - 0x0643 +
            listOf(0x067E, 0x0686, 0x0698, 0x06A9, 0x06AF, 0x06CC, 0x06C0, 0x0654, 0x200C) + (0x064B..0x0652)
        val hindi = (0x0900..0x0963) + (0x0971..0x097F) + listOf(0x200C, 0x200D)
        val english = resource("cities.csv").readText().lineSequence().drop(1).filter { it.isNotBlank() }
            .associate { it.substringBefore(',').toInt() to it.split(",")[1] }
        for ((language, letters) in listOf("fa" to persian.toSet(), "hi" to hindi.toSet())) {
            val pairs = namePairs(language)
            assertTrue(pairs.size > 10_000, "city-names-$language.csv has ${pairs.size} names")
            val bad = pairs.filter { (_, name) -> name.any { it != ' ' && it != '-' && it.code !in letters } }
            assertTrue(bad.isEmpty(), "city-names-$language.csv: ${bad.take(5)}")
            val sameAsEnglish = pairs.filter { (id, name) -> name.equals(english[id], ignoreCase = true) }
            assertTrue(sameAsEnglish.isEmpty(), "city-names-$language.csv: ${sameAsEnglish.take(5)}")
        }
    }

    @Test
    fun everyNameIsInUnicodesComposedForm() {
        // The city build writes NFC (tools/build-city-db.py): GeoNames had Bengali nukta letters precomposed and Arabic
        // marks out of canonical order, so the same name could be two strings.
        for (language in languages) {
            val bad = namePairs(language).filterNot { (_, name) -> Normalizer.isNormalized(name, Normalizer.Form.NFC) }
            assertTrue(bad.isEmpty(), "city-names-$language.csv: $bad")
        }
    }

    // --- Malay (WP6): city-names-ms.csv, Wikidata's Malay labels in Latin letters ---

    /**
     * The Malay names are Latin letters without marks, a space, a hyphen and an apostrophe, and none is the city's
     * English name written exactly as it is (`tools/build-city-db.py`, `MALAY_ALLOWED`): a city that Malay writes as
     * English does has no row and shows its English name. It is a short file beside Persian's and Hindi's, since
     * Wikidata labels the Malay names of few cities that the English ones do not already give, so it is not held to
     * their 10,000.
     */
    @Test
    fun malayNamesAreInPlainLatinLettersAndNeverTheEnglishNameItself() {
        val english = resource("cities.csv").readText().lineSequence().drop(1).filter { it.isNotBlank() }
            .associate { it.substringBefore(',').toInt() to it.split(",")[1] }
        val pairs = namePairs("ms")
        assertTrue(pairs.size > MALAY_FLOOR, "city-names-ms.csv has ${pairs.size} names")
        val bad = pairs.filterNot { (_, name) -> Regex("[A-Za-z' -]+").matches(name) }
        assertTrue(bad.isEmpty(), "city-names-ms.csv: ${bad.take(5)}")
        val sameAsEnglish = pairs.filter { (id, name) -> name == english[id] }
        assertTrue(sameAsEnglish.isEmpty(), "city-names-ms.csv: ${sameAsEnglish.take(5)}")
    }

    @Test
    fun aMalayInterfaceReadsTheMalayNamesFromTheBundle() = runTest {
        val repo = repository()
        repo.setLanguage("ms-MY")
        assertEquals("Kaherah", repo.displayName(360630))
        assertEquals("Kaherah", repo.search("kaherah").first().displayName)
        assertEquals("Cairo", repo.search("kaherah").first().name)
        assertEquals("Kaherah", repo.search("cairo").first().displayName)
    }

    // WP70 (Urdu city names), a delimited block.

    /** Lahore, whose plain he GeoNames had as a do-chashmi one, U+06BE: escapes, as the two look alike in some faces. */
    @Test
    fun lahoreIsWrittenWithThePlainHe() {
        assertEquals("\u0644\u0627\u06C1\u0648\u0631", namePairs("ur").toMap()[1172451])
    }

    /**
     * Every Urdu name is in the letters Urdu writes. GeoNames had some typed on an Arabic keyboard (پتوكى, وهران), one in
     * Sindhi and two half or wholly in another script, which an Urdu reader sees at once and an Urdu keyboard never types;
     * `tools/build-city-db.py` writes them in Urdu's letters (`urdu_name`, `NAME_FIXES`).
     */
    @Test
    fun urduNamesHoldOnlyLettersUrduWrites() {
        val foreign = namePairs("ur").mapNotNull { (id, name) ->
            name.filterNot { it in URDU_LETTERS || it in URDU_MARKS || it in URDU_PUNCTUATION }
                .map { "U+" + it.code.toString(16).uppercase().padStart(4, '0') }
                .takeIf { it.isNotEmpty() }?.let { "$id $name $it" }
        }
        assertEquals(emptyList(), foreign)
    }

    /**
     * The do-chashmi he only breathes on the consonant before it (بھ, تھ, گھ), with at most a haraka between the two. After
     * anything else, or at a word's start, it was typed for the plain he: «لاھور» is not how Urdu writes Lahore.
     */
    @Test
    fun aDoChashmiHeFollowsAConsonantItBreathesOn() {
        val misplaced = namePairs("ur").filter { (_, name) ->
            name.indices.any { i -> name[i] == '\u06BE' && name.take(i).trimEnd { it in URDU_MARKS }.lastOrNull().let { it == null || it !in BREATHED } }
        }
        assertEquals(emptyList(), misplaced)
    }

    /** Urdu writes an Arabic name's first alef without its hamza: ام البواقی, not أم البواقي. */
    @Test
    fun noWordOfAnUrduNameStartsWithAnAlefWithAHamza() {
        val arabic = namePairs("ur").filter { (_, name) ->
            name.split(' ', '-').any { it.startsWith('\u0623') || it.startsWith("\u0627\u0644\u0623") }
        }
        assertEquals(emptyList(), arabic)
    }

    // WP72 (Urdu city names: the older faults, and Pakistan's own cities), a delimited block.

    /**
     * Cities whose Urdu name was another place's or another word, or misspelt so that nobody who typed it right found them,
     * by the name each has since 22 December 2026 (`NAME_FIXES`, whose comments say what each had). The first nine are the
     * ones the review of the first Urdu package listed.
     */
    @Test
    fun citiesThatHadAnotherPlacesUrduNameHaveTheirOwn() {
        val file = namePairs("ur").toMap()
        val expected = mapOf(
            1169027 to "میرپور", // Mirpur, Azad Kashmir
            1275812 to "بھج", // Bhuj: Bhojpur
            1167821 to "پشین",
            1269217 to "جاورہ", // Jaora: "a pair"
            1273313 to "دہرہ دون",
            1269317 to "جام نگر",
            174991 to "ارارات",
            1276988 to "برگڑھ",
            1259110 to "قادیان", // Qadian, by its plain name
            1179790 to "ڈنگہ",
            1184075 to "بدوملہی",
            1254649 to "تنجاور",
            1259784 to "فیک", // Phek: "throw"
            1266976 to "کھڑگپور",
            1271113 to "گڈا",
            1278808 to "آمیٹ", // Amet: a man's name
            295365 to "دالیۃ الکرمل",
            585379 to "حاجی زین العابدین", // Haji Zeynalabdin: "hockey"
            680963 to "کونستانتسا", // Constanta, and Constantine below: Constantinople
            2501152 to "قسنطینہ",
            1732752 to "جوہر بہرو",
            1833747 to "السان",
            2636177 to "ٹانٹن", // Taunton: Wilton
            2639563 to "ریڈکار", // Redcar: Westfield
            2651048 to "ڈوور", // Dover: the strait
            3174051 to "مانتووا", // Mantua: its province
            4514746 to "ہیوبر ہائٹس، اوہائیو", // Huber Heights: Wayne Township
            4574989 to "کلیمسن، جنوبی کیرولائنا", // Clemson: Calhoun
            5293996 to "ایل میراج", // El Mirage: the Prophet's Ascension
            5325423 to "ازوسا، کیلیفورنیا", // Azusa: Gladstone
            5784607 to "ویسٹ ویلی سٹی، یوٹاہ", // West Valley City: Chesterfield
            72968 to "مأرب", // Marib: "Arabicised"
            147105 to "شوشا", // Shusha: Susa
            1061912 to "ماینتیرانو", // Maintirano: "in Trano"
            2065594 to "ماؤنٹ اسا", // Mount Isa: the Prophet Jesus's
            2977921 to "سینٹ-نازیر", // Saint-Nazaire: "views"
            2981512 to "سینٹ-اویرتیں", // Saint-Avertin: "women"
            3029706 to "بری-سور-مارن", // Bry-sur-Marne: "dying" for its river
            3840300 to "پریسیڈینسیا روکے سانس پینیا", // Presidencia Roque Saenz Pena: "presidency"
        )
        assertEquals(expected, expected.mapValues { (id, _) -> file[id] })
    }

    /**
     * Urdu writes every letter that Arabic and Persian do, so a city keeps its own: Ajman its ain, Hawalli its hah. Where a city of
     * the Arab lands has these letters alike in its Arabic and its Persian name, or a city of Iran or Afghanistan has them in its
     * Persian one, its Urdu name has them too. Written from the English they come out as other letters of the same sound, and
     * whoever types the city's name does not find it.
     */
    @Test
    fun arabAndPersianNamesKeepTheirOwnLettersInUrdu() {
        val urdu = namePairs("ur").toMap()
        val arabic = namePairs("ar").toMap()
        val persian = namePairs("fa").toMap()
        fun own(name: String) = name.substringBefore('،').filter { it in ARABIC_LETTERS_OF_THEIR_OWN }.toList().sorted()
        val rows = resource("cities.csv").readLines().drop(1).filter { it.isNotBlank() }.map { it.split(',') }
        val checked = rows.map { it[0].toInt() to it[4] }.filter { (id, country) ->
            id in urdu && id in persian &&
                (country in setOf("IR", "AF") || country in ARAB_LANDS && arabic[id]?.let(::own) == own(persian.getValue(id)))
        }.map { it.first }
        assertTrue(checked.size > 200, "${checked.size} names compared")
        val other = checked.filter { own(urdu.getValue(it)) != own(persian.getValue(it)) && it !in WITH_OTHER_LETTERS }
        assertEquals(emptyList(), other.map { "$it ${urdu[it]}, Persian ${persian[it]}" })
    }

    /** Names that had been read from the English letter by letter, by the name each city is called by. */
    @Test
    fun citiesReadFromTheEnglishHaveTheirOwnNames() {
        val file = namePairs("ur").toMap()
        val expected = mapOf(
            1270022 to "حصار", // Hisar
            1276867 to "برپیٹا", // Barpeta
            1185281 to "باگیرہاٹ", // Bagerhat
            1283582 to "براٹ نگر", // Biratnagar
            1215957 to "ترمذ", // Termez, of the Sunan
            1514588 to "اندیجان", // Andijan
            1133574 to "مہترلام", // Mehtarlam
            611717 to "تبلیسی", // Tbilisi
            585187 to "صابر آباد", // Sabirabad
            749780 to "چناق قلعہ", // Canakkale
            298333 to "شانلی اورفہ", // Sanliurfa
            609655 to "قاراغاندی", // Karaganda
            3194828 to "موستار", // Mostar
            3193044 to "پودگوریتسا", // Podgorica
            1735158 to "پیتالینگ جایا", // Petaling Jaya
            1736376 to "کوتا بھارو", // Kota Bharu, whose b breathes
            1790630 to "شیان", // Xi'an
            3161732 to "برگن", // Bergen
            3133895 to "ترومسو", // Tromso
            2188164 to "لوئر ہٹ", // Lower Hutt
            6185377 to "یلو نائف", // Yellowknife
            3075921 to "ہاویروف", // Havirov
            3518723 to "سان خوان باوتیستا توکستیپیک", // Tuxtepec, San Juan Bautista
        )
        assertEquals(expected, expected.mapValues { (id, _) -> file[id] })
    }

    /**
     * Every city of Pakistan in the list has an Urdu name but these. A row whose point is not the town's keeps its English name
     * alone, since an Urdu name would lead a reader to another place's prayer times.
     */
    @Test
    fun pakistansCitiesHaveUrduNamesButThese() {
        assertEquals(PAKISTAN_IN_ENGLISH, largestWithNoUrduName("PK", Int.MAX_VALUE))
    }

    /** And so has each of India's 300 largest. */
    @Test
    fun indiasLargestCitiesHaveUrduNamesButThese() {
        assertEquals(INDIA_IN_ENGLISH, largestWithNoUrduName("IN", 300))
    }

    private fun largestWithNoUrduName(country: String, size: Int): Set<Int> {
        val named = namePairs("ur").map { it.first }.toSet()
        return resource("cities.csv").readLines().drop(1).map { it.split(',') }.filter { it.size > 4 && it[4] == country }
            .take(size).map { it[0].toInt() }.filter { it !in named }.toSet()
    }

    /** Two cities of one region under one Urdu name could not be told apart, and one of them would give the other's prayer times. */
    @Test
    fun noTwoCitiesOfOneRegionReadAlikeInUrdu() {
        val rows = resource("cities.csv").readLines().drop(1).filter { it.isNotBlank() }.map { it.split(',') }.associateBy { it[0].toInt() }
        val alike = namePairs("ur").groupBy { (id, name) ->
            Triple(rows.getValue(id)[4], rows.getValue(id)[2], CityText.fold(name, "ur").replace(" ", ""))
        }.filterValues { it.size > 1 }
        assertEquals(emptyMap(), alike)
    }

    private companion object {
        /** Pakistan's rows with no Urdu name, each for its reason. */
        val PAKISTAN_IN_ENGLISH = setOf(
            1166547, // the smaller Sahiwal in Punjab, which the city would be mistaken for
            // A town's name on a point that is not the town's, 60 to 940 km away: Bahawalnagar, Arifwala, Shorkot, Hadali,
            // Mehrabpur, Fazilpur, Kot Ghulam Muhammad, Mangla.
            1332083, 11250625, 1164987, 1177397, 1170564, 1179255, 1173272, 1171050,
            // A second row under the name of a town that has it: Malakwal, Kamra, Khairpur.
            6457378, 1175082, 1174357,
            // Part of a city, a village or a hamlet, with no Urdu spelling to go by.
            1172993, 1106880, 1177064, 7046010, 1181887, 1175098, 1385128,
            7101024, // Dayal, 4 km from Dadyal (ڈڈیال) in Azad Kashmir: perhaps that town misspelt, but GeoNames has it apart
        )

        /** Of India's 300 largest rows, those with no settled Urdu name. */
        val INDIA_IN_ENGLISH = setOf(
            1258393, 12165956, 12501153, 11679708, 13308246, 1259239, 1254320, 8223943, 1267885, 12501195, 10263066,
            1258662, // a second row for Ramagundam, which has its name (8347656)
        )

        /** The letters Urdu shares with Arabic and Persian that have a second letter of the same sound. */
        const val ARABIC_LETTERS_OF_THEIR_OWN = "عحطصثذضظقغخ"

        val ARAB_LANDS = setOf(
            "AE", "BH", "DZ", "EG", "IQ", "JO", "KW", "LB", "LY", "MA", "MR", "OM", "PS", "QA", "SA", "SD", "SY", "TN", "YE",
        )

        /** Cities of those lands that Urdu calls by another name, or writes in another way. */
        val WITH_OTHER_LETTERS = setOf(
            7303419, // East Jerusalem: یروشلم, not القدس
            353229, // the Tenth of Ramadan, its number in figures
            2470656, // La Goulette, by its French name
            1148311, // Asadabad in Afghanistan, spelt as in Arabic
        )

        /** Urdu's alphabet, with its forms that carry a hamza (أ inside a word, ؤ, ئ, ۂ) and the round taa. */
        const val URDU_LETTERS = "ءآأؤئابپتٹثجچحخدڈذرڑزژسشصضطظعغفقکگلمنںوہۂۃھیے"

        /** The consonants a do-chashmi he breathes on. */
        const val BREATHED = "بپتٹجچدڈرڑکگلمن"

        /** The harakat and the superscript alef. */
        const val URDU_MARKS = "\u064B\u064C\u064D\u064E\u064F\u0650\u0651\u0652\u0670"

        /** What else a name holds: the comma before a state, a hyphen, «10 رمضان شہر»'s digits, an initial's full stop. */
        const val URDU_PUNCTUATION = " -.،0123456789"

        /** About 60 % of the 964 names (the Python test holds the same 600), so that a failed fetch cannot ship an empty file. */
        const val MALAY_FLOOR = 600
    }
}
