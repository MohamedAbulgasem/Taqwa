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

        /** As [found] writes it. */
        val place = "$name, $country"
        override fun toString() = "$place (row $row)"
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
     * it finds nothing: a person who took the row would have another place's prayer times. So too a name whose row the list
     * calls by one its people would not want to read.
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
     * a name another city of the country is listed under is here only where the city meant is far larger, and each such city
     * is said.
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
                    .filterNot { it.isFarSmallerThan(city) }
                    .forEach { unsaid += "$other, for $city, is the listed name of $it: take it out of OTHER_NAMES" }
            }
        }
        assertEquals(emptyList(), unsaid.toList())
    }

    /**
     * Two cities of one country that share an English name share it in the other languages too, listed there or not. So a name
     * one of them has here in another language shows both, unless the city meant is far larger, or the name is its alone; and
     * each such city or name is said.
     */
    @Test
    fun aNameInAnotherLanguageShowsACitysNamesakesInItsCountryUnlessItIsSaidHere() = runTest {
        val byEnglishName = cities.groupBy { it.country to it.folded }
        val otherEnglishNames = others.filter { it.language == "en" }.groupBy({ it.id }, { CityText.fold(it.typed) })
        val unsaid = ArrayList<String>()
        for (other in others.filter { it.language != "en" }) {
            val city = byId.getValue(other.id)
            val namesakes = (listOf(city.folded) + otherEnglishNames[city.id].orEmpty())
                .flatMap { byEnglishName[city.country to it].orEmpty() }.filter { it.id != city.id }.toSet()
            if (namesakes.isEmpty() || other.typed in ITS_ALONE) continue
            repo.setLanguage(other.language)
            val shown = repo.search(other.typed).mapTo(HashSet()) { it.id }
            namesakes.filterNot { it.id in shown }
                .filterNot { it.isFarSmallerThan(city) }
                .forEach { unsaid += "$other, for $city, does not show $it: give that one the name too, after its own, in brackets" }
        }
        assertEquals(emptyList(), unsaid)
    }

    private fun Listed.isFarSmallerThan(city: Listed) = city.place in FAR_LARGER_THAN_THEIR_NAMESAKES && row >= FAR_LARGER * city.row

    private companion object {
        val LANGUAGES = listOf("en", "ar", "bn", "fa", "fr", "hi", "id", "ms", "tr", "ur")

        /** A city is far larger than another when it stands this many times nearer the top of the list. */
        const val FAR_LARGER = 5

        /** The cities whose names here a smaller city of their country has too, listed under it or not. */
        val FAR_LARGER_THAN_THEIR_NAMESAKES = setOf(
            "Ataşehir, TR", // in Istanbul; and a quarter of İzmir.
            "Aurangabad, IN", // in Maharashtra; and a town of Bihar.
            "Aurora, US", // in Colorado; and a town of Ohio. The Aurora of Illinois, half its size, has the names too.
            "Bilāspur, IN", // in Chhattisgarh; and a town of Uttar Pradesh.
            "Buffalo, US", // in New York; and a town of Minnesota.
            "Cleveland, US", // in Ohio; and a town of Tennessee.
            "Dallas, US", // in Texas; and a town of Oregon.
            "Depok, ID", // in West Java; and a town by Yogyakarta.
            "Henderson, US", // in Nevada; and towns of Kentucky and North Carolina.
            "Jacksonville, US", // in Florida; and towns of North Carolina, Arkansas and Illinois.
            "Jodhpur, IN", // in Rajasthan; and a town of Gujarat.
            "Kawasaki, JP", // by Tokyo; and a town of Fukuoka.
            "Kharagpur, IN", // in West Bengal; and a town of Bihar.
            "Kota, IN", // in Rajasthan; and a town of Chhattisgarh.
            "Lexington, US", // in Kentucky; and a town of South Carolina.
            "Lincoln, US", // in Nebraska; and a town of California.
            "Long Beach, US", // in California; and towns of New York and Mississippi.
            "Louisville, US", // in Kentucky; and a town of Colorado.
            "Manhattan, US", // in New York; and the town in Kansas.
            "Münster, DE", // in Westphalia; and Munster in Lower Saxony.
            "Nagasaki, JP", // and a quarter of Tokyo.
            "Newark, US", // in New Jersey; and towns of Ohio, California and Delaware.
            "Newport, GB", // in Wales; and the towns of England.
            "Portland, US", // in Oregon; and the towns in Maine and Texas.
            "Rāmpur, IN", // in Uttar Pradesh; and a town 189 km from it, and one of Odisha.
            "Riverside, US", // in California; and a town of Ohio.
            "San José, CR", // the capital; and a town of Alajuela.
            "Saugor, IN", // Sagar in Madhya Pradesh; and a town of Karnataka.
            "Sendai, JP", // in Miyagi; and a town of Kagoshima.
            "Srinagar, IN", // in Kashmir; and the town in Uttarakhand.
            "Udaipur, IN", // in Rajasthan; and a town of that state, and the one in Tripura.
            "Vadodara, IN", // Baroda in Gujarat; and a town of Madhya Pradesh.
            "Vijayapura, IN", // Bijapur in Karnataka; and the towns of that name in Karnataka and Chhattisgarh.
            "Washington, US", // the capital; and towns of Utah and Illinois.
            "Xi’an, CN", // in Shaanxi; and Shiyan in Hubei, listed in Hindi as Xi’an is often written.
        )

        /** The names that are one city's alone, though a second row of its country shares its English name. */
        val ITS_ALONE = setOf(
            "ساهيوال", "ساهیوال", "সাহিওয়াল", // Sahiwal: the list puts the smaller before the city, 163 km away, so only the city has the name.
            "سیرام پور", // Serampore in West Bengal; Shrirampur in Maharashtra never went by it.
            "كاشان", "کاشان", "কাশান", // Kashan, which the list has twice, 2 km apart.
            "मऊनाथ भंजन", // the full name of Mau in the east of Uttar Pradesh.
            "مراغة", "مراغہ", // Maragheh in Azerbaijan. The other, a row in Khorasan, is no place that Wikidata knows.
            "الدندر", // Dinder, which the list has twice, 17 km apart.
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
                "Darjeeling" to "Dārjiling, IN",
                "Shahjahanpur" to "Shāhjānpur, IN",
                "Cooch Behar" to "Koch Bihār, IN",
                "Barrackpore" to "Bārākpur, IN",
                "Quneitra" to "Al Qunayţirah, SY",
                "Kafr Nabl" to "Kafranbel, SY",
                "Ouazzane" to "Ouezzane, MA",
                "Bojnord" to "Bojnūrd, IR",
                "Al Ruwais" to "Ar Ruways, AE",
                "Mussafah" to "Musaffah, AE",
                "Al Muglad" to "Al Mijlad, SD",
                "Luxembourg City" to "Luxembourg, LU",
                "Djibouti City" to "Djibouti, DJ",
                "Makiivka" to "Makiyivka, UA",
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
                "Susa" to "Sousse, TN",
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
                "برمنغهام" to "Birmingham, GB",
                "ميلانو" to "Milan, IT",
                "سول" to "Seoul, KR",
                "جاكرتا" to "Jakarta, ID",
                "بروكسيل" to "Brussels, BE",
                "لوس أنجلس" to "Los Angeles, US",
                "ميلبورن" to "Melbourne, AU",
                "أنطاكيا" to "Antakya, TR",
                "الفحيحيل" to "Al Faḩāḩīl, KW",
                "بيت حانون" to "Bayt Ḩānūn, PS",
                "الخرطوم بحري" to "Khartoum North, SD",
                "كادوقلي" to "Kadugli, SD",
                "كيسمايو" to "Kismayo, SO",
                "دكار" to "Dakar, SN",
                "كربلاء المقدسة" to "Karbala, IQ",
                "القربوللي" to "Qaşr al Qarabūllī, LY",
                "محج قلعة" to "Makhachkala, RU",
                "تفليس" to "Tbilisi, GE",
                "أبوت آباد" to "Abbottabad, PK",
                "الله آباد" to "Prayagraj, IN",
                "سلهت" to "Sylhet, BD",
                "جوهانسبرج" to "Johannesburg, ZA",
                "هامبورج" to "Hamburg, DE",
                "زيوريخ" to "Zürich, CH",
                "واشنطن العاصمة" to "Washington, US",
                "تورونتو" to "Toronto, CA",
                "خميني شهر" to "Khomeynī Shahr, IR",
                "كهرمان مرعش" to "Kahramanmaraş, TR",
                "قطانية" to "Catania, IT",
                "أبسالة" to "Uppsala, SE",
                "ويلكوم" to "Welkom, ZA",
                "جنوب دبلن" to "South Dublin, IE",
                "أونيتشا" to "Onitsha, NG",
                "كارشياكا" to "Karşıyaka, TR",
                "إيذج" to "Īz̄eh, IR",
                "طريف كلباء" to "Ţarīf Kalbā, AE",
                "كوسيري" to "Kousséri, CM",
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
                "نیو یارک" to "New York City, US",
                "ٹورنٹو" to "Toronto, CA",
                "ملبورن" to "Melbourne, AU",
                "بارسلونا" to "Barcelona, ES",
                "کنگسٹن" to "Kingston, JM",
                "پاناما سٹی" to "Panama City, PA",
                "بینکاک" to "Bangkok, TH",
                "جکارتا" to "Jakarta, ID",
                "کٹھمنڈو" to "Kathmandu, NP",
                "عشق آباد" to "Ashgabat, TM",
                "مقدیشو" to "Mogadishu, SO",
                "کوبانی" to "‘Ayn al ‘Arab, SY",
                "راٹرڈیم" to "Rotterdam, NL",
                "بڈاپسٹ" to "Budapest, HU",
                "القطیف" to "Al Qaţīf, SA",
                "شرم الشیخ" to "Sharm el-Sheikh, EG",
                "بنی سویف" to "Banī Suwayf, EG",
                "ماردین" to "Mardin, TR",
                "کیمبرج" to "Cambridge, GB",
                "تدمر" to "Tadmur, SY",
                "سامراء" to "Sāmarrā’, IQ",
                "گولڈ کوسٹ" to "Gold Coast, AU",
                "ایسٹ لندن" to "East London, ZA",
                "کاؤلون" to "Kowloon, HK",
                "سان خوسے" to "San José, CR",
                "ویلنیوس" to "Vilnius, LT",
                "ایٹوبیکو" to "Etobicoke, CA",
                "ریورسائیڈ" to "Riverside, US",
                "پالما" to "Palma, ES",
                "چندی گڑھ" to "Chandigarh, IN",
                "بارہ مولہ" to "Bāramūla, IN",
                "مرشد آباد" to "Murshidābād, IN",
                "سید پور" to "Saidpur, BD",
                "بدر" to "Badr Ḩunayn, SA",
                "ثول" to "Thuwal, SA",
                "کلبا" to "Kalbā, AE",
                "مردف" to "Mirdif, AE",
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
                "روتردام" to "Rotterdam, NL",
                "برادفورد" to "Bradford, GB",
                "هولیر" to "Erbil, IQ",
                "کوبانی" to "‘Ayn al ‘Arab, SY",
                "پنانگ" to "George Town, MY",
                "پورت الیزابت" to "Gqeberha, ZA",
                "بارسلونا" to "Barcelona, ES",
                "گرنوبل" to "Grenoble, FR",
                "کازان" to "Kazan, RU",
                "انطاکیه" to "Antakya, TR",
                "نواکشوت" to "Nouakchott, MR",
                "مگادیشو" to "Mogadishu, SO",
                "واشنگتن دی سی" to "Washington, US",
                "قرطبه" to "Córdoba, ES",
                "لکسینگتون" to "Lexington, US",
                "سان مارینو" to "San Marino, SM",
                "باستر" to "Basseterre, KN",
                "کوردوبا" to "Córdoba, AR",
                "کرخ" to "Karukh, AF",
                "تمیرتاو" to "Temirtau, KZ",
                "تخماق" to "Tokmok, KG",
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
                "मैनचेस्टर" to "Manchester, GB",
                "एम्स्टर्डम" to "Amsterdam, NL",
                "टोरंटो" to "Toronto, CA",
                "नैरोबी" to "Nairobi, KE",
                "मदुरै" to "Madurai, IN",
                "देवबंद" to "Deoband, IN",
                "सैंटियागो" to "Santiago, CL",
                "उस्मानाबाद" to "Dharashiv, IN",
                "होशंगाबाद" to "Narmadapuram, IN",
                "तूतीकोरिन" to "Thoothukudi, IN",
                "त्रिशूर" to "Thrissur, IN",
                "बेंगलोर" to "Bengaluru, IN",
                "थाने" to "Thāne, IN",
                "चिटगांव" to "Chattogram, BD",
                "कुमिल्ला" to "Comilla, BD",
                "मांडले" to "Mandalay, MM",
                "सिकंदरिया" to "Alexandria, EG",
                "रामपुर" to "Rāmpur, IN",
                "ननकाना साहिब" to "Nankana Sahib, PK",
                "लेगोस" to "Lagos, NG",
                "सिएटल" to "Seattle, US",
                "पुदुचेरी" to "Puducherry, IN",
                "हरात" to "Herāt, AF",
                "काठमाण्डु" to "Kathmandu, NP",
                "नामपेन्ह" to "Phnom Penh, KH",
                "पाल्मा" to "Palma, ES",
                "आखन" to "Aachen, DE",
                "लाँग बीच" to "Long Beach, US",
                "किशनगंज" to "Kishanganj, IN",
                "सितरा" to "Sitrah, BH",
                "उनैज़ाह" to "Unaizah, SA",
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
                "সান ফ্রান্সিসকো" to "San Francisco, US",
                "সান্তিয়াগো" to "Santiago, CL",
                "তাইপে" to "Taipei, TW",
                "ফ্রাঙ্কফুর্ট" to "Frankfurt am Main, DE",
                "কোপেনহেগেন" to "Copenhagen, DK",
                "দারুস সালাম" to "Dar es Salaam, TZ",
                "ভেলোর" to "Vellore, IN",
                "গুয়াংজু" to "Guangzhou, CN",
                "শিয়ান" to "Xi’an, CN",
                "সাইগন" to "Ho Chi Minh City, VN",
                "পালমিরা" to "Tadmur, SY",
                "গোয়াদর" to "Gwadar, PK",
                "মোরাদাবাদ" to "Morādābād, IN",
                "সাহারানপুর" to "Sahāranpur, IN",
                "তিরুপতি" to "Tirupati, IN",
                "নয়ডা" to "Noida, IN",
                "মৌলভীবাজার" to "Maulavi Bāzār, BD",
                "সুনামগঞ্জ" to "Sunāmganj, BD",
                "পটুয়াখালী" to "Patuakhali, BD",
                "মানিকগঞ্জ" to "Mānikganj, BD",
                "পিরোজপুর" to "Pirojpur, BD",
                "খাগড়াছড়ি" to "Khagrachhari, BD",
                "রহিম ইয়ার খান" to "Rahim Yar Khan, PK",
                "মোম্বাসা" to "Mombasa, KE",
                "পোর্ট এলিজাবেথ" to "Gqeberha, ZA",
                "নুর-সুলতান" to "Astana, KZ",
                "স্লাউ" to "Slough, GB",
                "মন্ট্রিয়াল" to "Montréal, CA",
                "হ্যামিল্টন" to "Hamilton, CA",
                "গুড়গাঁও" to "Gurugram, IN",
                "কালিকট" to "Kozhikode, IN",
                "হামবুর্গ" to "Hamburg, DE",
                "রিও ডি জেনেরিও" to "Rio de Janeiro, BR",
                "কিয়োতো" to "Kyoto, JP",
                "লেক্সিংটন" to "Lexington, US",
                "ইজলিংটন" to "Islington, GB",
                "রিভারসাইড" to "Riverside, US",
                "রুবে" to "Roubaix, FR",
                "ভানতা" to "Vantaa, FI",
                "পুচং" to "Puchong, MY",
                "সেরাঙ্গুন" to "Serangoon, SG",
                "বদর" to "Badr Ḩunayn, SA",
                "নেল্লোর" to "Nellore, IN",
                "উটি" to "Ooty, IN",
                "বুর দুবাই" to "Bur Dubai, AE",
                "ফৈজাবাদ" to "Fyzābād, IN",
            ),
        )

        /** The names left out because the row that bears them is somewhere else, in the language they are typed in. */
        val NOWHERE = listOf(
            // The row stands by Hafar al-Batin; the city is at Khamis Mushait, 1,174 km away.
            "ar-LY" to "مدينة الملك فيصل العسكرية",
            // The row is in Rajshahi Division; the Mohammadpur people know is in Dhaka, 225 km away.
            "bn-BD" to "মোহাম্মদপুর",
            // The row stands there, but the list calls it ‘Aţārūt, the settlement's name. To go in once the row is called Qalandia.
            "en" to "Qalandia",
            "ar-LY" to "قلنديا",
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
            // Two towns of America are listed in Persian under the very name.
            ("fa-IR" to "ریدینگ") to listOf("Reading, US", "Reading, US", "Reading, GB"),
            // Hyderabad in India, thirty times the size, has the word in Bengali too.
            ("bn-BD" to "হায়দ্রাবাদ") to listOf("Hyderabad, IN", "Hyderabad, PK"),
            // Cities of one country whose names are one word in the script, though English writes them apart: all show.
            ("hi-IN" to "सिकन्दराबाद") to listOf("Secunderabad, IN", "Sikandarābād, IN"),
            ("ur-PK" to "ردر پور") to listOf("Rudrapur, IN", "Rūdarpur, IN"),
            ("bn-BD" to "শ্রীরামপুর") to listOf("Shrīrāmpur, IN", "Shrirampur, IN", "Srirāmpur, IN"),
            ("ar-LY" to "بيتسبرج") to listOf("Pittsburgh, US", "Pittsburg, US", "Pittsburg, US"),
            ("fa-IR" to "پیتسبرگ") to listOf("Pittsburgh, US", "Pittsburg, US", "Pittsburg, US"),
            // Shirvan in the north-east of Iran has the very name; Azerbaijan's is listed as Şirvan.
            ("en" to "Shirvan") to listOf("Shīrvān, IR", "Şirvan, AZ"),
            // Tajikistan's Qayroqqum is called Guliston now, as the city of Uzbekistan is.
            ("en" to "Guliston") to listOf("Guliston, UZ", "Qayroqqum, TJ"),
            // Afghanistan's city is listed under the name; India's, which reads the same, had none.
            ("ur-PK" to "فیض آباد") to listOf("Fayzabad, AF", "Fyzābād, IN"),
            // And in Hindi it is the other way round.
            ("hi-IN" to "फ़ैज़ाबाद") to listOf("Fyzābād, IN", "Fayzabad, AF"),
            // Bihar's Jamalpur is listed under it.
            ("hi-IN" to "जमालपुर") to listOf("Jamālpur, IN", "Jamālpur, BD"),
            // Spain's is meant first; Argentina's, nine times its size, comes after it.
            ("ar-LY" to "قرطبة") to listOf("Córdoba, ES", "Córdoba, AR"),
            // A town of Iraq bears the name of Egypt's.
            ("tr-TR" to "İskenderiye") to listOf("Alexandria, EG", "Nāḩiyat al Iskandarīyah, IQ"),
            // Syria's Raqqa is meant first; a quarter of Kuwait is written the same.
            ("ur-PK" to "الرقہ") to listOf("Ar Raqqah, SY", "Ar Riqqah, KW"),
            // Two towns either side of the border, one of Iran and one of Turkmenistan.
            ("fa-IR" to "سرخس") to listOf("Sarakhs, IR", "Sarahs, TM"),
            // India's is the larger; the one in Badakhshan, listed as Fayzabad, is written so as often.
            ("en" to "Faizabad") to listOf("Fyzābād, IN", "Fayzabad, AF"),
            // Haryana's city, and the town by Dushanbe with the old fortress.
            ("en" to "Hissar") to listOf("Hisar, IN", "Hisor, TJ"),
            // The Saudi city, and a quarter of Doha.
            ("ar-LY" to "عنيزة") to listOf("Unaizah, SA", "Al ‘Unayzah, QA"),
            // Spain's is meant first; Venezuela's is listed by the older name the two share.
            ("ar-LY" to "فالنسيا") to listOf("Valencia, ES", "Valenciennes, FR", "Valencia, VE"),
            // Afghanistan's is listed so; India's is written both ways.
            ("bn-BD" to "ফয়জাবাদ") to listOf("Fayzabad, AF", "Fyzābād, IN"),
            // One Arabic spelling for the Korean city and for Guangzhou, which is also written «غوانزو».
            ("ar-LY" to "غوانغجو") to listOf("Gwangju, KR", "Guangzhou, CN"),
        )
    }
}
