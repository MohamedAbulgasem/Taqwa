package world.taqwa.app.widget

import world.taqwa.app.domain.Prayer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * The one sentence a prayer widget gives a screen reader (accessibility round 2, spec §6): the
 * Prayer screen ring's own words, the next prayer's name, how long until it and its time, with the
 * day's rows after it where the widget draws them.
 */
class PrayerWidgetSpeechTest {

    private val countdown = "%1\$s in %2\$s, at %3\$s"
    private val soon = "%1\$s in under a minute, at %2\$s"

    @Test
    fun fillWritesEachPlaceWhereItStands() {
        assertEquals(
            "Dhuhr in 1 hour, 5 minutes, at 13:42",
            PrayerWidgetSpeech.fill(countdown, "Dhuhr", "1 hour, 5 minutes", "13:42"),
        )
        // Turkish puts the duration before the name ("%2$s sonra %1$s, saat %3$s").
        assertEquals(
            "1 saat 5 dakika sonra Öğle, saat 13:42",
            PrayerWidgetSpeech.fill("%2\$s sonra %1\$s, saat %3\$s", "Öğle", "1 saat 5 dakika", "13:42"),
        )
    }

    @Test
    fun fillReadsTheIphonesPlacesAsWell() {
        assertEquals(
            "Dhuhr in 1 hour, 5 minutes, at 13:42",
            PrayerWidgetSpeech.fill("%1\$@ in %2\$@, at %3\$@", "Dhuhr", "1 hour, 5 minutes", "13:42"),
        )
        assertEquals(
            "এক মিনিটেরও কম সময়ে যোহর, ১৩:৪২-এ",
            PrayerWidgetSpeech.fill("এক মিনিটেরও কম সময়ে %1\$@, %2\$@-এ", "যোহর", "১৩:৪২"),
        )
    }

    @Test
    fun aValueGoesInAsItIsAndIsNeverFilledInTurn() {
        assertEquals("%2\$s in 5, at x", PrayerWidgetSpeech.fill(countdown, "%2\$s", "5", "x"))
        // A place with no value stays as it is.
        assertEquals("Dhuhr in %2\$s, at %3\$s", PrayerWidgetSpeech.fill(countdown, "Dhuhr"))
    }

    @Test
    fun withNoHonestCountdownTheSentenceIsTheNameAndTheTime() {
        assertEquals(
            "Dhuhr, 13:42",
            PrayerWidgetSpeech.sentence("Dhuhr", "13:42", null, countdown, soon) { fail("no duration is said") },
        )
    }

    @Test
    fun underAMinuteTakesTheSoonTemplate() {
        assertEquals(
            "Dhuhr in under a minute, at 13:42",
            PrayerWidgetSpeech.sentence("Dhuhr", "13:42", 0L, countdown, soon) { fail("no duration is said") },
        )
    }

    @Test
    fun theDurationIsTheCallersFromWholeHoursAndMinutes() {
        assertEquals(PrayerWidgetSpeech.Parts(1, 5), PrayerWidgetSpeech.parts(65))
        assertEquals(PrayerWidgetSpeech.Parts(0, 1), PrayerWidgetSpeech.parts(1))
        assertEquals(PrayerWidgetSpeech.Parts(2, 0), PrayerWidgetSpeech.parts(120))
        assertEquals(PrayerWidgetSpeech.Parts(23, 59), PrayerWidgetSpeech.parts(1439))
        var asked: PrayerWidgetSpeech.Parts? = null
        val said = PrayerWidgetSpeech.sentence("Dhuhr", "13:42", 65L, countdown, soon) { parts ->
            asked = parts
            "1 hour, 5 minutes"
        }
        assertEquals("Dhuhr in 1 hour, 5 minutes, at 13:42", said)
        assertEquals(PrayerWidgetSpeech.Parts(1, 5), asked)
    }

    @Test
    fun aTwelveHourTimeStaysOneUnitInsideTheSentence() {
        // The ring's rule (isolatedClock): a time that holds anything but digits and a colon goes
        // between a first-strong isolate and its pop, so an Urdu sentence cannot say "PM 1:42".
        assertEquals(
            "Dhuhr in 1 hour, 5 minutes, at \u20681:42 PM\u2069",
            PrayerWidgetSpeech.sentence("Dhuhr", "1:42 PM", 65L, countdown, soon) { "1 hour, 5 minutes" },
        )
        assertEquals("Dhuhr, \u20681:42 PM\u2069", PrayerWidgetSpeech.sentence("Dhuhr", "1:42 PM", null, countdown, soon) { "" })
        // A 24-hour time in any digits comes back as it is.
        assertEquals(
            "الظهر بعد ساعة، الساعة ١٣:٤٢",
            PrayerWidgetSpeech.sentence("الظهر", "١٣:٤٢", 60L, "%1\$s بعد %2\$s، الساعة %3\$s", soon) { "ساعة" },
        )
    }

    @Test
    fun theRowsFollowTheSentenceEachByItsSpokenName() {
        val sentence = "Dhuhr in 1 hour, 5 minutes, at 13:42"
        assertEquals(
            "$sentence. Fajr, 5:10. Dhuhr, 12:52. Asr, 16:03. Maghrib, 18:32. Isha, 19:50",
            PrayerWidgetSpeech.withRows(sentence, day("Fajr · الفجر", "Dhuhr · الظهر", "Asr · العصر", "Maghrib · المغرب", "Isha · العشاء"), "en"),
        )
    }

    @Test
    fun eachInterfaceSpeaksItsOwnNamesNotTheDrawnPair() {
        assertEquals(
            "x. Sabah, 5:10. Öğle, 12:52. İkindi, 16:03. Akşam, 18:32. Yatsı, 19:50",
            PrayerWidgetSpeech.withRows("x", day("Sabah · الفجر", "Öğle · الظهر", "İkindi · العصر", "Akşam · المغرب", "Yatsı · العشاء"), "tr"),
        )
        assertEquals(
            "x. الفجر, 5:10. الظهر, 12:52. العصر, 16:03. المغرب, 18:32. العشاء, 19:50",
            PrayerWidgetSpeech.withRows("x", day("الفجر", "الظهر", "العصر", "المغرب", "العشاء"), "ar"),
        )
    }

    @Test
    fun aRowsTwelveHourTimeIsIsolatedToo() {
        val rows = listOf(WidgetPrayerRow(Prayer.MAGHRIB, "Maghrib · المغرب", "6:32 PM", isCurrent = false))
        assertEquals("x. Maghrib, \u20686:32 PM\u2069", PrayerWidgetSpeech.withRows("x", rows, "en"))
    }

    @Test
    fun noRowsLeaveTheSentenceAsItIs() {
        assertEquals("Dhuhr, 13:42", PrayerWidgetSpeech.withRows("Dhuhr, 13:42", emptyList(), "en"))
    }

    // -- The list a card draws, Sunrise in it where the card draws it (widget sunrise, D7) ------

    private fun listCard(sunriseName: String, sunriseClock: String = "6:41") = WidgetContent(
        nextPrayerDisplayName = "Dhuhr · الظهر",
        countdownMinutes = 65,
        nextClockTime = "12:52",
        rows = day("Fajr · الفجر", "Dhuhr · الظهر", "Asr · العصر", "Maghrib · المغرب", "Isha · العشاء"),
        ringProgress = 0.5f,
        countdownLabel = "Dhuhr in",
        sunrise = WidgetPrayerRow(Prayer.SUNRISE, sunriseName, sunriseClock, isCurrent = false),
    )

    @Test
    fun aListThatDrawsSunriseSaysItAfterFajrByItsSpokenName() {
        val sentence = "Dhuhr in 1 hour, 5 minutes, at 12:52"
        assertEquals(
            "$sentence. Fajr, 5:10. Sunrise, 6:41. Dhuhr, 12:52. Asr, 16:03. Maghrib, 18:32. Isha, 19:50",
            PrayerWidgetSpeech.withList(sentence, listCard("Sunrise · الشروق"), "en", drawsSunrise = true),
        )
        assertEquals(
            "x. Fajr, 5:10. Lever du soleil, 6:41. Dhuhr, 12:52. Asr, 16:03. Maghrib, 18:32. Isha, 19:50",
            PrayerWidgetSpeech.withList("x", listCard("Lever du soleil · الشروق"), "fr", drawsSunrise = true),
        )
        assertEquals(
            "x. الفجر, 5:10. الشروق, 6:41. الظهر, 12:52. العصر, 16:03. المغرب, 18:32. العشاء, 19:50",
            PrayerWidgetSpeech.withList("x", listCard("الشروق"), "ar", drawsSunrise = true),
        )
    }

    @Test
    fun aListThatDoesNotDrawSunriseIsSaidAsTheRowsAlwaysWere() {
        val content = listCard("Sunrise · الشروق")
        assertEquals(
            PrayerWidgetSpeech.withRows("x", content.rows, "en"),
            PrayerWidgetSpeech.withList("x", content, "en", drawsSunrise = false),
        )
        val none = content.copy(sunrise = null)
        assertEquals(
            PrayerWidgetSpeech.withRows("x", none.rows, "en"),
            PrayerWidgetSpeech.withList("x", none, "en", drawsSunrise = true),
        )
    }

    @Test
    fun aTwelveHourSunriseIsIsolatedLikeEveryRow() {
        val said = PrayerWidgetSpeech.withList("x", listCard("Sunrise · الشروق", "6:41 AM"), "en", drawsSunrise = true)
        assertTrue(said.contains("Sunrise, ${Char(0x2068)}6:41 AM${Char(0x2069)}. Dhuhr"), said)
    }

    private fun day(vararg names: String): List<WidgetPrayerRow> {
        val prayers = listOf(Prayer.FAJR, Prayer.DHUHR, Prayer.ASR, Prayer.MAGHRIB, Prayer.ISHA)
        val times = listOf("5:10", "12:52", "16:03", "18:32", "19:50")
        return prayers.indices.map { i -> WidgetPrayerRow(prayers[i], names[i], times[i], isCurrent = i == 2) }
    }
}
