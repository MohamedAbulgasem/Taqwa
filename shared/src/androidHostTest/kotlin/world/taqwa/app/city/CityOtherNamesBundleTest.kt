package world.taqwa.app.city

import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The other names a city is found by, on the real bundle (`city-other-names.csv`, written from `OTHER_NAMES` in
 * `tools/build-city-db.py`): what people type, and the city they mean; and the rules of the table that need the search's own
 * folding. The rules that do not, a comma or a name written twice, are `tools/test_build_city_db.py`'s, which also holds the
 * file to the table.
 *
 * A name of the table can come to be a city's listed one, or the listed one that stands before a bracket can change, when a
 * names file is put right: the messages say which line to change, and `tools/build-city-db.py --other-only` writes the file.
 */
class CityOtherNamesBundleTest {

    private fun file(name: String): File {
        val moduleRelative = File("src/commonMain/composeResources/files/$name")
        return if (moduleRelative.exists()) moduleRelative else File("shared/src/commonMain/composeResources/files/$name")
    }

    private fun rows(name: String): List<String> = file(name).readLines().drop(1).filter { it.isNotBlank() }

    private val repo = CityRepository(
        loadCsv = { file("cities.csv").readText() },
        loadNames = { language -> file("city-names-$language.csv").readText() },
        loadOtherNames = { file("city-other-names.csv").readText() },
    )

    private class Listed(val id: Int, val name: String, val country: String, val row: Int) {
        val folded = CityText.fold(name)
        override fun toString() = "$name, $country (row $row)"
    }

    /** The list, a city's place in it counted from 1: it is sorted by population, the largest first. */
    private val cities: List<Listed> by lazy {
        rows("cities.csv").mapIndexed { index, line ->
            val fields = line.split(',')
            Listed(fields[0].toInt(), fields[1], fields[4], index + 1)
        }
    }

    private val byId: Map<Int, Listed> by lazy { cities.associateBy { it.id } }

    /** The names a language's file holds, by city. English has none: its names are the list's own. */
    private val listedNames: Map<String, Map<Int, String>> by lazy {
        LANGUAGES.associateWith { language ->
            if (language == "en") emptyMap() else
                rows("city-names-$language.csv").associate { it.substringBefore(',').toInt() to it.substringAfter(',') }
        }
    }

    private class Other(val language: String, val id: Int, val name: String) {
        val folded = CityText.fold(name, if (language == "en") "" else language)

        /** What is typed: "George Town (Penang)" is there for Penang. */
        val typed = if (name.endsWith(")")) name.substringAfterLast('(').dropLast(1) else name

        /** The city's own name before the bracket, where there is one. */
        val own = if (name.endsWith(")")) name.substringBeforeLast(" (") else null
        override fun toString() = "$language $id «$name»"
    }

    private val others: List<Other> by lazy {
        rows("city-other-names.csv").map { line ->
            val fields = line.split(',')
            assertEquals(3, fields.size, "language,id,name: $line")
            Other(fields[0], fields[1].toInt(), fields[2])
        }
    }

    private fun folded(name: String, language: String) = CityText.fold(name, if (language == "en") "" else language)

    /** The names a language's file holds, folded, by city. */
    private fun foldedNames(language: String): Map<Int, String> =
        listedNames.getValue(language).mapValues { (_, name) -> folded(name, language) }

    /** The cities a whole folded name is the listed one of, in English or in the language of [local], its [foldedNames]. */
    private fun owners(local: Map<Int, String>): Map<String, Set<Listed>> {
        val owners = HashMap<String, MutableSet<Listed>>()
        for (city in cities) for (name in listOfNotNull(city.folded, local[city.id])) owners.getOrPut(name) { LinkedHashSet(1) } += city
        return owners
    }

    private suspend fun found(languageTag: String, query: String): List<String> {
        repo.setLanguage(languageTag)
        return repo.search(query).map { "${it.name}, ${it.countryCode}" }
    }

    @Test
    fun whatPeopleTypeFindsTheCityTheyMeanFirst() = runTest {
        assertTrue(TYPED.values.sumOf { it.size } >= 120, "${TYPED.values.sumOf { it.size }} names")
        val missed = TYPED.flatMap { (languageTag, names) ->
            names.mapNotNull { (query, city) ->
                val first = found(languageTag, query).firstOrNull()
                if (first == city) null else "$languageTag «$query» finds $first, not $city"
            }
        }
        assertEquals(emptyList(), missed)
    }

    @Test
    fun whereAnotherCitySharesTheNameTheOneMeantIsAmongTheFirstThree() = runTest {
        for ((typed, expected) in SHARED) {
            val (languageTag, query) = typed
            assertEquals(expected, found(languageTag, query).take(expected.size), "$languageTag «$query»")
        }
    }

    /**
     * A row of the list can stand far from the place its name is known for. The well-known name is then no row's, and typing
     * it finds nothing: a person who took the row would have another place's prayer times.
     */
    @Test
    fun aNameWhosePlaceNoRowOfTheListStandsAtFindsNothing() = runTest {
        val shown = NOWHERE.mapNotNull { (languageTag, query) ->
            found(languageTag, query).takeIf { it.isNotEmpty() }?.let { "$languageTag «$query» finds $it" }
        }
        assertEquals(emptyList(), shown)
    }

    @Test
    fun aRowFoundByAnotherNameReadsAsItAlwaysDid() = runTest {
        // The city's own name in the app's language, its region and country: nothing says which name found it.
        for ((languageTag, typed, own) in listOf(
            Triple("en", "Mecca", "Makkah"),
            Triple("ar-LY", "Mecca", "مكة المكرمة"),
            Triple("ur-PK", "چنئی", "چینائی"),
            Triple("tr-TR", "München", "Münih"),
        )) {
            repo.setLanguage(languageTag)
            val city = repo.search(typed).first()
            assertEquals(own, city.displayName, "$languageTag $typed")
            assertEquals(repo.search(own).first(), city, "$languageTag $typed")
        }
    }

    @Test
    fun everyOtherNameIsOfACityInTheListAndInALanguageOfTheApp() {
        assertTrue(others.size > 2_000, "${others.size} names")
        assertEquals(emptyList(), others.filter { it.id !in byId || it.language !in LANGUAGES }.map { it.toString() })
    }

    @Test
    fun anOtherNameHasThreeLettersOnceFolded() {
        val short = others.filter { other ->
            folded(other.typed, other.language).count { it.isLetter() || it.category.code.startsWith("M") } < 3
        }
        assertEquals(emptyList(), short.map { it.toString() })
    }

    /** Two names that fold alike are one to the search. Under a language it reads English's other names and the language's. */
    @Test
    fun noOtherNameStandsTwiceInALanguage() {
        for (language in LANGUAGES) {
            val twice = others.filter { it.language == "en" || it.language == language }
                .groupBy { it.folded }.values.filter { it.size > 1 }.map { it.toString() }
            assertEquals(emptyList(), twice, language)
        }
    }

    @Test
    fun noOtherNameIsOneItsCityIsListedUnder() {
        val listed = others.filter { other ->
            val own = listedNames[other.language]?.get(other.id)
            other.folded == byId.getValue(other.id).folded || (own != null && other.folded == folded(own, other.language))
        }
        assertEquals(emptyList(), listed.map { "$it is the city's listed name: take it out of OTHER_NAMES" })
    }

    @Test
    fun aNameWrittenAfterItsCitysOwnStandsAfterTheListedOne() {
        val stale = others.mapNotNull { other ->
            val listed = listedNames[other.language]?.get(other.id) ?: byId.getValue(other.id).name
            if (other.own == null || other.own == listed) null else "$other: the city is listed as «$listed»"
        }
        assertEquals(emptyList(), stale)
    }

    /**
     * Typing the whole name of a city, in English or in the app's language, never puts another city above it by one of these
     * names, unless that one is far larger: Madinah above Medina, Ohio, is what a person who types "Medina" wants. And it
     * never takes a city out of the list.
     *
     * Only a name that starts with what is typed can do either, since a later word stands below every start. So it is the
     * names that begin with the whole name of another city that are looked at, in each language's search, and a city counts
     * only where it was in the list: Sé in Benin stands below thirty others for "se" with these names or without them.
     */
    @Test
    fun noOtherNamePutsACityAboveOneWhoseOwnNameIsTypedUnlessItIsFarLarger() {
        val offenders = ArrayList<String>()
        for (language in LANGUAGES) {
            val local = foldedNames(language)
            fun Listed.ownNameStartsWith(typed: String) = folded.startsWith(typed) || local[id]?.startsWith(typed) == true
            val owners = owners(local)
            // For each whole name of a city, typed: the cities that only their other names bring above it.
            val above = HashMap<Pair<String, Listed>, MutableMap<Listed, Other>>()
            for (other in others) {
                if (other.language != "en" && other.language != language) continue
                val city = byId.getValue(other.id)
                for (end in 1..other.folded.length) {
                    val typed = other.folded.take(end)
                    if (city.ownNameStartsWith(typed)) continue
                    owners[typed]?.filter { it.row > city.row }?.forEach { above.getOrPut(typed to it) { LinkedHashMap() }[city] = other }
                }
            }
            for ((typedName, newcomers) in above) {
                val (typed, owner) = typedName
                val place = 1 + cities.subList(0, owner.row - 1).count { it.ownNameStartsWith(typed) }
                if (place > LIMIT) continue
                newcomers.filterKeys { owner.row < FAR_LARGER * it.row }.forEach { (city, other) ->
                    offenders += "$other puts $city above $owner for «$typed» in $language: write it after the city's own name, in brackets"
                }
                if (place + newcomers.size > LIMIT) offenders += "${newcomers.values} take $owner out of the list for «$typed» in $language"
            }
        }
        assertEquals(emptyList(), offenders)
    }

    /**
     * Where two cities of one country answer to a name, a person who types it may take the wrong one, and its prayer times. So
     * a name another city of the country is listed under is here only where the city meant is far larger, and each is said.
     */
    @Test
    fun noOtherNameIsAnotherCitysInTheSameCountryUnlessItIsFarLargerAndSaidHere() {
        val unsaid = LinkedHashSet<String>()
        for (language in LANGUAGES) {
            val owners = owners(foldedNames(language))
            for (other in others) {
                if (other.language != "en" && other.language != language) continue
                val city = byId.getValue(other.id)
                owners[folded(other.typed, other.language)].orEmpty()
                    .filter { it.id != city.id && it.country == city.country }
                    .filterNot { other.typed in FAR_LARGER_NAMESAKES && it.row >= FAR_LARGER * city.row }
                    .forEach { unsaid += "$other, for $city, is the listed name of $it: take it out of OTHER_NAMES" }
            }
        }
        assertEquals(emptyList(), unsaid.toList())
    }

    private companion object {
        val LANGUAGES = listOf("en", "ar", "bn", "fa", "fr", "hi", "id", "ms", "tr", "ur")

        /** A city is far larger than another when it stands this many times nearer the top of the list. */
        const val FAR_LARGER = 5

        /** The names that a smaller city of the same country is listed under. */
        val FAR_LARGER_NAMESAKES = setOf(
            "Baroda", // Vadodara in Gujarat; and a town of Madhya Pradesh.
            "Bijapur", // Vijayapura in Karnataka; and a town of Chhattisgarh.
            "Sagar", // Saugor in Madhya Pradesh; and a town of Karnataka.
            "واشنطن", // Washington, D.C.; and towns of Utah and Illinois.
            "واشینگتن", // The same in Persian; and the town of Utah.
            "খড়গপুর", // Kharagpur in West Bengal; and a town of Bihar.
        )

        /** How many cities the search screen lists: the default of [CityRepository.search]. */
        const val LIMIT = 30

        /** What a person types, in the language the app is in, and the city they mean, by its name in the list. */
        val TYPED = mapOf(
            "en" to listOf(
                "Mecca" to "Makkah, SA",
                "mekka" to "Makkah, SA",
                "Medina" to "Madinah, SA",
                "Jiddah" to "Jeddah, SA",
                "Riad" to "Riyadh, SA",
                "Al Ahsa" to "Al Hufūf, SA",
                "Jubail" to "Al Jubayl, SA",
                "Al Quds" to "Jerusalem, IL",
                "Khan Younis" to "Khān Yūnis, PS",
                "Jenin" to "Janīn, PS",
                "Al Khalil" to "Hebron, PS",
                "Deira" to "Dayrah, AE",
                "Khor Fakkan" to "Khawr Fakkān, AE",
                "Hodeidah" to "Al Ḩudaydah, YE",
                "Arbil" to "Erbil, IQ",
                "Duhok" to "Dihok, IQ",
                "Halab" to "Aleppo, SY",
                "Daraa" to "Dar‘ā, SY",
                "Kobani" to "‘Ayn al ‘Arab, SY",
                "Palmyra" to "Tadmur, SY",
                "Fayoum" to "Al Fayyum, EG",
                "Al Qahirah" to "Cairo, EG",
                "Banghazi" to "Benghazi, LY",
                "Misurata" to "Misratah, LY",
                "Derna" to "Darnah, LY",
                "Kufra" to "Al Jawf, LY",
                "Alger" to "Algiers, DZ",
                "Djerba" to "Houmt Souk, TN",
                "Fez" to "Fes, MA",
                "Marrakech" to "Marrakesh, MA",
                "Dar el Beida" to "Casablanca, MA",
                "Al Fashir" to "El Fasher, SD",
                "Muqdisho" to "Mogadishu, SO",
                "Hargeisa" to "Hargeysa, SO",
                "Tombouctou" to "Timbuktu, ML",
                "Urfa" to "Şanlıurfa, TR",
                "Antep" to "Gaziantep, TR",
                "Esfahan" to "Isfahan, IR",
                "Ahwaz" to "Ahvaz, IR",
                "Qandahar" to "Kandahār, AF",
                "Pindi" to "Rawalpindi, PK",
                "Lyallpur" to "Faisalabad, PK",
                "Bombay" to "Mumbai, IN",
                "Calcutta" to "Kolkata, IN",
                "Madras" to "Chennai, IN",
                "Bangalore" to "Bengaluru, IN",
                "Poona" to "Pune, IN",
                "Baroda" to "Vadodara, IN",
                "Banaras" to "Varanasi, IN",
                "Allahabad" to "Prayagraj, IN",
                "Vizag" to "Visakhapatnam, IN",
                "Trivandrum" to "Thiruvananthapuram, IN",
                "Cochin" to "Kochi, IN",
                "Calicut" to "Kozhikode, IN",
                "Chittagong" to "Chattogram, BD",
                "Dacca" to "Dhaka, BD",
                "Rangoon" to "Yangon, MM",
                "Saigon" to "Ho Chi Minh City, VN",
                "Peking" to "Beijing, CN",
                "Canton" to "Guangzhou, CN",
                "Jogja" to "Yogyakarta, ID",
                "Solo" to "Surakarta, ID",
                "Penang" to "George Town, MY",
                "Melaka" to "Malacca, MY",
                "Alma-Ata" to "Almaty, KZ",
                "Nur-Sultan" to "Astana, KZ",
                "Samarqand" to "Samarkand, UZ",
                "Buxoro" to "Bukhara, UZ",
                "Andijan" to "Andijon, UZ",
                "Tiflis" to "Tbilisi, GE",
                "Kiev" to "Kyiv, UA",
                "Kharkov" to "Kharkiv, UA",
                "Odessa" to "Odesa, UA",
                "Kishinev" to "Chisinau, MD",
                "Moskva" to "Moscow, RU",
                "St Petersburg" to "Saint Petersburg, RU",
                "Shkup" to "Skopje, MK",
                "Üsküp" to "Skopje, MK",
                "Prishtina" to "Pristina, XK",
                "Salonica" to "Thessaloníki, GR",
                "Lefkoşa" to "Nicosia, CY",
                "München" to "Munich, DE",
                "munchen" to "Munich, DE",
                "Muenchen" to "Munich, DE",
                "Cologne" to "Köln, DE",
                "Nürnberg" to "Nuremberg, DE",
                "Wien" to "Vienna, AT",
                "Genève" to "Geneva, CH",
                "Genf" to "Geneva, CH",
                "Den Haag" to "The Hague, NL",
                "Bruxelles" to "Brussels, BE",
                "Antwerpen" to "Antwerp, BE",
                "Ghent" to "Gent, BE",
                "Roma" to "Rome, IT",
                "Milano" to "Milan, IT",
                "Napoli" to "Naples, IT",
                "Torino" to "Turin, IT",
                "Firenze" to "Florence, IT",
                "Venezia" to "Venice, IT",
                "Lisboa" to "Lisbon, PT",
                "Seville" to "Sevilla, ES",
                "Göteborg" to "Gothenburg, SE",
                "goteborg" to "Gothenburg, SE",
                "København" to "Copenhagen, DK",
                "kobenhavn" to "Copenhagen, DK",
                "Helsingfors" to "Helsinki, FI",
                "Warszawa" to "Warsaw, PL",
                "Praha" to "Prague, CZ",
                "București" to "Bucharest, RO",
                "NYC" to "New York City, US",
                "Port Elizabeth" to "Gqeberha, ZA",
                "Joburg" to "Johannesburg, ZA",
                "Kaapstad" to "Cape Town, ZA",
            ),
            // The names under English work under the other languages too: the German ones, say, under Turkish and Arabic.
            "tr-TR" to listOf(
                "Mecca" to "Makkah, SA",
                "München" to "Munich, DE",
                "Köln" to "Köln, DE",
                "Den Haag" to "The Hague, NL",
                "Mekke-i Mükerreme" to "Makkah, SA",
                "Medine-i Münevvere" to "Madinah, SA",
                "Kudüs-ü Şerif" to "Jerusalem, IL",
                "Han Yunus" to "Khān Yūnis, PS",
                "Mezar-ı Şerif" to "Mazār-e Sharīf, AF",
                "Nişabur" to "Neyshābūr, IR",
                "Semerkand" to "Samarkand, UZ",
                "İpek" to "Pejë, XK",
                "Köprülü" to "Veles, MK",
            ),
            "fr-FR" to listOf(
                "Al-Qods" to "Jerusalem, IL",
                "Machhad" to "Mashhad, IR",
                "Koufra" to "Al Jawf, LY",
                "Salonique" to "Thessaloníki, GR",
                "Rangoun" to "Yangon, MM",
                "Göteborg" to "Gothenburg, SE",
            ),
            "id-ID" to listOf(
                "Mekah" to "Makkah, SA",
                "Jedah" to "Jeddah, SA",
                "Damsyik" to "Damascus, SY",
                "Naisabur" to "Neyshābūr, IR",
                "Kalkuta" to "Kolkata, IN",
                "Wina" to "Vienna, AT",
                "Bombay" to "Mumbai, IN",
            ),
            "ms-MY" to listOf(
                "Mekah" to "Makkah, SA",
                "Patani" to "Pattani, TH",
                "Johor Baru" to "Johor Bahru, MY",
                "Saigon" to "Ho Chi Minh City, VN",
            ),
            "ar-LY" to listOf(
                "Mecca" to "Makkah, SA",
                "Wien" to "Vienna, AT",
                "مكة المشرفة" to "Makkah, SA",
                "الأحساء" to "Al Hufūf, SA",
                "بيت المقدس" to "Jerusalem, IL",
                "القدس الشريف" to "Jerusalem, IL",
                "الشام" to "Damascus, SY",
                "اللاذقية" to "Latakia, SY",
                "طرابلس الشام" to "Tripoli, LB",
                "طرابلس الغرب" to "Tripoli, LY",
                "الكفرة" to "Al Jawf, LY",
                "الخرطوم" to "Khartoum, SD",
                "جربة" to "Houmt Souk, TN",
                "سبتة" to "Ceuta, ES",
                "استانبول" to "Istanbul, TR",
                "بخارا" to "Bukhara, UZ",
                "بومباي" to "Mumbai, IN",
                "بطرسبرغ" to "Saint Petersburg, RU",
                "كولونيا" to "Köln, DE",
            ),
            "ur-PK" to listOf(
                "مکہ مکرمہ" to "Makkah, SA",
                "بیت المقدس" to "Jerusalem, IL",
                "بصرہ" to "Basrah, IQ",
                "لائلپور" to "Faisalabad, PK",
                "پنڈی" to "Rawalpindi, PK",
                "میرپور" to "New Mirpur City, PK",
                "حب چوکی" to "Hub, PK",
                "چنئی" to "Chennai, IN",
                "کلکتہ" to "Kolkata, IN",
                "دلی" to "Delhi, IN",
                "لکھنو" to "Lucknow, IN",
                "بنارس" to "Varanasi, IN",
                "بمبئی" to "Mumbai, IN",
                "رنگون" to "Yangon, MM",
            ),
            "fa-IR" to listOf(
                "مکه مکرمه" to "Makkah, SA",
                "مدینه منوره" to "Madinah, SA",
                "بیت المقدس" to "Jerusalem, IL",
                "نیشاپور" to "Neyshābūr, IR",
                "قسنطینه" to "Constantine, DZ",
                "آلماتی" to "Almaty, KZ",
                "مدرس" to "Chennai, IN",
                "کیف" to "Kyiv, UA",
                "ونیز" to "Venice, IT",
                "ژنو" to "Geneva, CH",
            ),
            "hi-IN" to listOf(
                "मुंबई" to "Mumbai, IN",
                "बंबई" to "Mumbai, IN",
                "कलकत्ता" to "Kolkata, IN",
                "मद्रास" to "Chennai, IN",
                "बनारस" to "Varanasi, IN",
                "इलाहाबाद" to "Prayagraj, IN",
                "गुड़गांव" to "Gurugram, IN",
                "जिद्दा" to "Jeddah, SA",
                "मस्कत" to "Muscat, OM",
                "येरुशलम" to "Jerusalem, IL",
                "रंगून" to "Yangon, MM",
            ),
            "bn-BD" to listOf(
                "মুম্বাই" to "Mumbai, IN",
                "কোলকাতা" to "Kolkata, IN",
                "মাদ্রাজ" to "Chennai, IN",
                "চিটাগাং" to "Chattogram, BD",
                "নোয়াখালী" to "Maijdi, BD",
                "নারায়ণগঞ্জ" to "Narayanganj, BD",
                "জেরুজালেম" to "Jerusalem, IL",
                "মসুল" to "Mosul, IQ",
                "জিদ্দা" to "Jeddah, SA",
                "রেঙ্গুন" to "Yangon, MM",
                "ইস্তানবুল" to "Istanbul, TR",
            ),
        )

        /** The names left out because the row that bears them is somewhere else, in the language they are typed in. */
        val NOWHERE = listOf(
            // The row stands by Hafar al-Batin; the city is at Khamis Mushait, 1,174 km away.
            "ar-LY" to "مدينة الملك فيصل العسكرية",
            // The row is in Rajshahi Division; the Mohammadpur people know is in Dhaka, 225 km away.
            "bn-BD" to "মোহাম্মদপুর",
        )

        /** The names another city shares, or begins with, each with the head of its list down to the city meant. */
        val SHARED = mapOf(
            // Dhaka's Mirpur and Mirpur Khas in Sindh are both larger than the city in Azad Kashmir.
            ("en" to "Mirpur") to listOf("Mirpur Model Thana, BD", "Mirpur Khas, PK", "New Mirpur City, PK"),
            // Algeria's Saïda has the very name, and Sa‘īdābād begins with it, so Sidon's stands after its own.
            ("en" to "Saida") to listOf("Saïda, DZ", "Sa‘īdābād, IR", "Sidon, LB"),
            // India's Lalitpur has the very name.
            ("en" to "Lalitpur") to listOf("Lalitpur, IN", "Pātan, NP"),
            // Tangerang, a city of two million, begins with it.
            ("en" to "Tanger") to listOf("Tangerang, ID", "Tangier, MA"),
            // Hyderabad in India, thirty times the size, has the word in Bengali too.
            ("bn-BD" to "হায়দ্রাবাদ") to listOf("Hyderabad, IN", "Hyderabad, PK"),
        )
    }
}
