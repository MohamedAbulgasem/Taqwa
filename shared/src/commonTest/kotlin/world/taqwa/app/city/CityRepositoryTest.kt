package world.taqwa.app.city

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CityRepositoryTest {

    private val csv = """
        id,name,region,country,countryCode,lat,lon,tz
        2643743,London,England,United Kingdom,GB,51.50853,-0.12574,Europe/London
        3458449,Londrina,Parana,Brazil,BR,-23.31028,-51.16278,America/Sao_Paulo
        6058560,London,Ontario,Canada,CA,42.98339,-81.23304,America/Toronto
        2643736,Londonderry,Northern Ireland,United Kingdom,GB,54.99721,-7.30917,Europe/London
        360630,Cairo,Cairo Governorate,Egypt,EG,30.06263,31.24967,Africa/Cairo
        999999,Nowhereton,,Freedonia,FD,10.0,10.0,Etc/UTC
    """.trimIndent()

    /** Cairo and the London everyone means have Arabic names; the rest deliberately do not. */
    private val arabicNames = """
        id,name
        360630,القاهرة
        2643743,لندن
    """.trimIndent()

    private val frenchNames = """
        id,name
        360630,Le Caire
    """.trimIndent()

    /** Only Cairo has a Malay name, as in the bundle (city-names-ms.csv holds the few cities Malay names otherwise). */
    private val malayNames = """
        id,name
        360630,Kaherah
    """.trimIndent()

    private var namesLoaded = 0

    private fun repository() = CityRepository(
        loadCsv = { csv },
        loadNames = { language ->
            namesLoaded++
            when (language) {
                "ar" -> arabicNames
                "fr" -> frenchNames
                "ms" -> malayNames
                else -> null
            }
        },
    )

    private val repo = repository()

    @Test
    fun aLoadedNameIsThereWithoutWaitingOnceTheListIsReadInTheLanguage() = runTest {
        // About's first frame (SettingsRoutes): the unit city's name from what is loaded, never a name and then another.
        val r = repository()
        r.setLanguage("ar")
        assertNull(r.loadedDisplayName(360630))
        assertEquals("القاهرة", r.displayName(360630))
        assertEquals("القاهرة", r.loadedDisplayName(360630))
        assertEquals("Londrina", r.loadedDisplayName(3458449))
        assertNull(r.loadedDisplayName(1))
        r.setLanguage("fr")
        assertNull(r.loadedDisplayName(360630))
        assertEquals("Le Caire", r.displayName(360630))
        assertEquals("Le Caire", r.loadedDisplayName(360630))
    }

    @Test
    fun theListIsReadInALanguageOnlyOnceSomethingHasAskedForItThere() = runTest {
        val r = repository()
        r.setLanguage("ar-LY")
        assertFalse(r.isReadIn("ar-LY"))
        r.displayName(1)
        assertTrue(r.isReadIn("ar-LY"))
        assertFalse(r.isReadIn("fr"))
        r.setLanguage("fr")
        // Pointed at French, but what is in memory is still the Arabic reading.
        assertTrue(r.isReadIn("ar"))
        r.displayName(1)
        assertFalse(r.isReadIn("ar"))
    }

    @Test
    fun searchIsCaseInsensitiveAndPrefixMatched() = runTest {
        val results = repo.search("lond")
        assertEquals(4, results.size)
    }

    @Test
    fun mostPopulousMatchComesFirst() = runTest {
        val first = repo.search("lond").first()
        assertEquals("London", first.name)
        assertEquals("GB", first.countryCode)
    }

    @Test
    fun regionDistinguishesTheElevenLondons() = runTest {
        val londons = repo.search("london").filter { it.name == "London" }
        assertEquals(setOf("England", "Ontario"), londons.map { it.region }.toSet())
    }

    @Test
    fun timezoneSurvivesIntoTheGeoLocation() = runTest {
        val g = repo.search("cairo").first().toGeoLocation()
        assertEquals("Africa/Cairo", g.timeZoneId)
        assertEquals("EG", g.countryCode)
    }

    @Test
    fun blankQueryReturnsNothingRatherThanEverything() = runTest {
        assertTrue(repo.search("   ").isEmpty())
    }

    @Test
    fun limitIsRespected() = runTest {
        assertEquals(2, repo.search("lond", limit = 2).size)
    }

    @Test
    fun unmappedAdmin1CodeYieldsEmptyRegionButStillParses() = runTest {
        val results = repo.search("nowhereton")
        assertEquals(1, results.size)
        val city = results.first()
        assertEquals("", city.region)
        assertEquals("Freedonia", city.countryName)
        assertEquals("FD", city.countryCode)
    }

    @Test
    fun nearestPicksLondonUkOverLondonOntario() = runTest {
        // A GPS fix in central London, UK — much closer to 51.50853,-0.12574 than to the
        // Ontario London on the other side of the Atlantic.
        val nearest = repo.nearest(51.5, -0.12)
        assertEquals("London", nearest?.name)
        assertEquals("GB", nearest?.countryCode)
    }

    @Test
    fun nearestPicksCairoForAPointCloserToCairo() = runTest {
        val nearest = repo.nearest(30.1, 31.3)
        assertEquals("Cairo", nearest?.name)
        assertEquals("EG", nearest?.countryCode)
    }

    @Test
    fun nearestOnEmptyDatabaseReturnsNull() = runTest {
        val empty = CityRepository(loadCsv = { "id,name,region,country,countryCode,lat,lon,tz" })
        assertEquals(null, empty.nearest(51.5, -0.12))
    }

    @Test
    fun anArabicQueryFindsTheCityByItsArabicName() = runTest {
        repo.setLanguage("ar-LY")
        val results = repo.search("القاه")
        assertEquals(1, results.size)
        assertEquals("Cairo", results.first().name)
        assertEquals("القاهرة", results.first().localizedName)
    }

    @Test
    fun anArabicQueryFoldsHarakatAndAlefVariants() = runTest {
        repo.setLanguage("ar")
        // Typed without the taa marbuta and with a hamza-less alef — still Cairo.
        assertEquals("Cairo", repo.search("القاهره").firstOrNull()?.name)
    }

    @Test
    fun englishStillMatchesUnderAnArabicInterfaceAndShowsTheArabicName() = runTest {
        repo.setLanguage("ar")
        val cairo = repo.search("cairo").single()
        assertEquals("Cairo", cairo.name)
        assertEquals("القاهرة", cairo.displayName)
    }

    @Test
    fun aCityWithNoTranslatedNameFallsBackToEnglish() = runTest {
        repo.setLanguage("ar")
        val londrina = repo.search("londrina").single()
        assertEquals(null, londrina.localizedName)
        assertEquals("Londrina", londrina.displayName)
    }

    @Test
    fun anEnglishInterfaceLoadsNoNamesAtAll() = runTest {
        repo.setLanguage("en-GB")
        assertEquals("Cairo", repo.search("cairo").single().displayName)
        assertEquals(0, namesLoaded)
    }

    @Test
    fun aLanguageWithNoBundledFileSimplyHasNoTranslations() = runTest {
        repo.setLanguage("de-DE")
        assertEquals("Cairo", repo.search("cairo").single().displayName)
        assertEquals(0, namesLoaded, "German is not one of the six, so no file should be read")
    }

    @Test
    fun rankingAndLimitAreUnchangedByTheTranslations() = runTest {
        repo.setLanguage("ar")
        val results = repo.search("lond")
        assertEquals(4, results.size)
        assertEquals(listOf("England", "Parana", "Ontario", "Northern Ireland"), results.map { it.region })
        assertEquals("لندن", results.first().displayName)
        assertEquals(2, repo.search("lond", limit = 2).size)
    }

    @Test
    fun changingLanguageDropsAndReloadsTheNameMap() = runTest {
        repo.setLanguage("ar")
        assertEquals("القاهرة", repo.search("cairo").single().displayName)
        assertEquals(1, namesLoaded)

        // The same language again must not re-read the file...
        repo.setLanguage("ar-EG")
        assertEquals("القاهرة", repo.search("cairo").single().displayName)
        assertEquals(1, namesLoaded)

        // ...but a different one must, and the Arabic map must be gone.
        repo.setLanguage("fr")
        val cairo = repo.search("cairo").single()
        assertEquals("Le Caire", cairo.displayName)
        assertEquals(2, namesLoaded)
        assertEquals(null, repo.search("lond").first().localizedName)
    }

    @Test
    fun searchFoldsMarksInTheEnglishNamesToo() = runTest {
        val marked = CityRepository(loadCsv = {
            """
                id,name,region,country,countryCode,lat,lon,tz
                745044,İstanbul,Istanbul,Turkey,TR,41.01384,28.94966,Europe/Istanbul
                2657896,Zürich,Zurich,Switzerland,CH,47.36667,8.55,Europe/Zurich
            """.trimIndent()
        })
        assertEquals("İstanbul", marked.search("istanbul").single().name)
        assertEquals("Zürich", marked.search("zurich").single().name)
    }

    @Test
    fun nearestCarriesTheLocalizedNameToo() = runTest {
        repo.setLanguage("ar")
        val nearest = repo.nearest(30.1, 31.3)
        assertEquals("Cairo", nearest?.name)
        assertEquals("القاهرة", nearest?.displayName)
    }

    @Test
    fun aPersianOrHindiQueryIsFoldedAsThatLanguagesNamesAre() = runTest {
        // Under Persian a name with a non-joiner is found typed without it on an Arabic keyboard (its yeh for the
        // Persian one); under Hindi a name with a nukta is found typed without it.
        val names = CityRepository(
            loadCsv = { csv },
            loadNames = { language ->
                when (language) {
                    "fa" -> "id,name\n360630,\u0642\u0627\u0647\u0631\u0647\n2643736,\u0644\u0646\u062F\u0646\u200C\u062F\u0631\u06CC"
                    "hi" -> "id,name\n360630,\u0915\u093C\u093E\u0939\u093F\u0930\u093E"
                    else -> null
                }
            },
        )
        names.setLanguage("fa-IR")
        assertEquals("Londonderry", names.search("\u0644\u0646\u062F\u0646\u062F\u0631\u064A").single().name)
        assertEquals("\u0644\u0646\u062F\u0646\u200C\u062F\u0631\u06CC", names.search("\u0644\u0646\u062F\u0646\u200C\u062F\u0631\u06CC").single().displayName)
        assertEquals("Cairo", names.search("\u0642\u0627\u0647\u0631\u0647").single().name)
        names.setLanguage("hi-IN")
        assertEquals("\u0915\u093C\u093E\u0939\u093F\u0930\u093E", names.search("\u0915\u093E\u0939\u093F\u0930\u093E").single().displayName)
    }

    @Test
    fun aPunctuationOnlyQueryMatchesNothingWithoutBecomingABlankQuery() = runTest {
        assertTrue(repo.search("...").isEmpty())
    }

    @Test
    fun aMalayInterfaceShowsTheMalayNameAndFindsItByIt() = runTest {
        val r = repository()
        r.setLanguage("ms-MY")
        assertEquals("Kaherah", r.displayName(360630))
        val byMalay = r.search("kaherah").single()
        assertEquals("Cairo", byMalay.name)
        assertEquals("Kaherah", byMalay.displayName)
        // The English name always finds it too, and shows the Malay one.
        assertEquals("Kaherah", r.search("cairo").single().displayName)
        // A city the Malay file lacks shows its English name.
        assertEquals("London", r.displayName(2643743))
        assertEquals("London", r.search("london").first().displayName)
    }

    // WP74 (a city's other names), a delimited block.

    private val worldCsv = """
        id,name,region,country,countryCode,lat,lon,tz
        1275339,Mumbai,Maharashtra,India,IN,19.07283,72.88261,Asia/Kolkata
        2867714,Munich,Bavaria,Germany,DE,48.13743,11.57549,Europe/Berlin
        104515,Makkah,Mecca Region,Saudi Arabia,SA,21.42664,39.82563,Asia/Riyadh
        1170295,Mirpur Khas,Sindh,Pakistan,PK,25.5276,69.01255,Asia/Karachi
        1169027,New Mirpur City,Azad Kashmir,Pakistan,PK,33.14782,73.75187,Asia/Karachi
        1137168,Khanabad,Kunduz,Afghanistan,AF,36.68304,69.11279,Asia/Kabul
        1,Old Mirpur,,Freedonia,FD,10.0,10.0,Etc/UTC
        2,Mirpurton,,Freedonia,FD,11.0,10.0,Etc/UTC
    """.trimIndent()

    private val worldOtherNames = """
        language,id,name
        ar,104515,مكة المشرفة
        en,104515,Mecca
        en,104515,Mekka
        en,1169027,Mirpur
        en,1275339,Bombay
        en,2867714,München
        fa,1137168,خان${'\u200C'}آباد
        ur,1275339,بمبئی
    """.trimIndent()

    private var otherNamesRead = 0

    /** The cities above, with [otherNames] for the file of other names, and Arabic's name for Makkah alone. */
    private fun world(otherNames: String? = worldOtherNames) = CityRepository(
        loadCsv = { worldCsv },
        loadNames = { language -> if (language == "ar") "id,name\n104515,مكة المكرمة" else null },
        loadOtherNames = {
            otherNamesRead++
            otherNames
        },
    )

    private fun List<City>.names() = map { it.name }

    @Test
    fun aCityIsFoundByAnotherNameAndItsRowShowsItsOwn() = runTest {
        val r = world()
        for (typed in listOf("Mecca", "mecca", "mec", "MEKKA")) {
            val makkah = r.search(typed).single()
            assertEquals("Makkah", makkah.displayName, typed)
            assertNull(makkah.localizedName, typed)
            assertEquals(r.search("makkah").single(), makkah, typed)
        }
        assertEquals(listOf("Mumbai"), r.search("Bombay").names())
        // Nothing else reads the other names: the name of a city, and the nearest one's, are the list's.
        assertEquals("Makkah", r.displayName(104515))
        assertEquals("Makkah", r.loadedDisplayName(104515))
        assertEquals("Mumbai", r.nearest(19.0, 72.8)?.displayName)
    }

    @Test
    fun anEnglishOtherNameWorksInEveryLanguageAndAnotherLanguagesOnlyInItsOwn() = runTest {
        val r = world()
        for (languageTag in listOf("en-GB", "ar-LY", "tr-TR", "ur-PK", "de-DE")) {
            r.setLanguage(languageTag)
            assertEquals(listOf("Makkah"), r.search("mecca").names(), languageTag)
        }
        r.setLanguage("ar")
        assertEquals("مكة المكرمة", r.search("mecca").single().displayName)
        assertEquals(listOf("Makkah"), r.search("مكه المشرفه").names())
        assertTrue(r.search("بمبئی").isEmpty(), "Urdu's name for Mumbai, under Arabic")
        r.setLanguage("ur")
        assertEquals(listOf("Mumbai"), r.search("بمبئی").names())
        assertTrue(r.search("مكة المشرفة").isEmpty(), "Arabic's name for Makkah, under Urdu")
        r.setLanguage("en")
        assertTrue(r.search("بمبئی").isEmpty(), "Urdu's name for Mumbai, under English")
    }

    @Test
    fun anOtherNameIsFoldedAsItsLanguagesNamesAre() = runTest {
        val r = world()
        for (typed in listOf("München", "munchen", "MÜNCHEN")) assertEquals(listOf("Munich"), r.search(typed).names(), typed)
        r.setLanguage("fa")
        assertEquals(listOf("Munich"), r.search("munchen").names())
        // Persian's, with its non-joiner, without it, with a space for it, and with a plain alef.
        for (typed in listOf("خان\u200Cآباد", "خانآباد", "خان آباد", "خان\u200Cاباد")) {
            assertEquals(listOf("Khanabad"), r.search(typed).names(), typed)
        }
    }

    @Test
    fun aCityIsListedOnceAtTheBetterTierOfAllItsNamesAndInTheListsOrder() = runTest {
        // "mirpur" starts Mirpur Khas and Mirpurton; it is a later word of New Mirpur City, which its other name brings
        // up between the two, and of Old Mirpur, which has no other name and stays below them.
        assertEquals(listOf("Mirpur Khas", "New Mirpur City", "Mirpurton", "Old Mirpur"), world().search("mirpur").names())
        assertEquals(listOf("Mirpur Khas", "Mirpurton", "New Mirpur City", "Old Mirpur"), world(otherNames = null).search("mirpur").names())
        // Found by its own name and by both of its others ("m"): once, where the list has it.
        assertEquals(
            listOf("Mumbai", "Munich", "Makkah", "Mirpur Khas", "New Mirpur City", "Mirpurton", "Old Mirpur"),
            world().search("m").names(),
        )
        assertEquals(listOf("Mumbai", "Munich"), world().search("m", limit = 2).names())
    }

    @Test
    fun theOtherNamesAreReadByTheFirstSearchInALanguageAndByNothingElse() = runTest {
        val r = world()
        // What a launch asks for: a city's name, and the city of a fix. Neither needs the other names, so neither reads them.
        r.displayName(104515)
        r.nearest(21.4, 39.8)
        r.forFix(21.4, 39.8, "Asia/Riyadh")
        r.byId(104515)
        assertEquals(0, otherNamesRead, "read by something other than a search")
        r.search("mecca")
        r.search("bombay")
        r.setLanguage("en-US")
        r.search("mecca")
        assertEquals(1, otherNamesRead)
        r.setLanguage("ar")
        r.displayName(104515)
        assertEquals(1, otherNamesRead, "read for a city's name in a new language")
        r.search("mecca")
        r.setLanguage("ar-EG")
        r.search("mecca")
        assertEquals(2, otherNamesRead)
    }

    @Test
    fun withoutTheFileOrWithARowItCannotReadTheSearchIsAsItWas() = runTest {
        for (file in listOf(null, "", "language,id,name", "language,id,name\n\nen,104515\nen,x,Mecca\nen,104515,\nen,77,Atlantis\nxx,104515,Mecca")) {
            val r = world(file)
            assertTrue(r.search("mecca").isEmpty(), "$file")
            assertTrue(r.search("atlantis").isEmpty(), "$file")
            assertEquals(listOf("Makkah"), r.search("makkah").names(), "$file")
        }
    }
}
