package world.taqwa.app.widget

import world.taqwa.app.domain.ObligatoryPrayers
import world.taqwa.app.domain.Prayer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Sunrise on the two list cards (the widget sunrise design, D1, D3, D4): the mirror carries each
 * day's sunrise only while Show sunrise is on, and the content hands the row day's to the cards in
 * a field of its own. Nothing that counts (next, current, countdown, ring, labels, the five rows)
 * ever sees it.
 */
class WidgetSunriseTest {

    private val hour = 3_600L
    private val midnight = 1_757_116_800L // an arbitrary local midnight, in epoch seconds

    /**
     * Day [index]'s five prayers, each [shift] minutes after its whole hour: by default day 1's are
     * a minute later than day 0's, so a row's day can be told by its time.
     */
    private fun day(index: Int, shift: Int = index): List<ScheduledPrayer> =
        listOf(Prayer.FAJR to 5, Prayer.DHUHR to 12, Prayer.ASR to 15, Prayer.MAGHRIB to 18, Prayer.ISHA to 20).map { (prayer, h) ->
            val clock = "${h.toString().padStart(2, '0')}:0$shift"
            ScheduledPrayer(prayer, midnight + index * 24 * hour + h * hour + shift * 60, clock, index)
        }

    /** Yesterday's Isha, carried at day −1: the ring's start from midnight to Fajr. */
    private val carriedIsha = ScheduledPrayer(Prayer.ISHA, midnight - 4 * hour, "20:00", -1)

    /** Written on day 0 between Dhuhr and Asr, Show sunrise off: the mirror as the build before Sunrise wrote it. */
    private val off = WidgetSnapshot(
        nextPrayer = Prayer.ASR,
        countdownMinutes = 120,
        nextClockTime = "15:00",
        allClockTimes = day(0).associate { it.prayer to it.clockTime },
        currentPrayer = Prayer.DHUHR,
        languageTag = "en-US",
        ringProgress = 0.25f,
        countdownLabel = "Asr in",
        nextPrayerEpochSeconds = midnight + 15 * hour,
        previousPrayerEpochSeconds = midnight + 12 * hour,
        schedule = listOf(carriedIsha) + day(0) + day(1),
        arabicIndicDigits = true,
    )

    /** The same moment with Show sunrise on. */
    private val on = off.copy(sunriseClockTimes = mapOf(0 to "06:00", 1 to "06:01"))

    // -- The mirror ---------------------------------------------------------------------------

    /** What 926966f04, the build before Sunrise, writes for [off], taken from that build. */
    private val offBytes = "ASR|120|15:00|FAJR=05:00;DHUHR=12:00;ASR=15:00;MAGHRIB=18:00;ISHA=20:00|DHUHR|en-US|0.25|Asr in" +
        "|1757170800|1757160000|ISHA@1757102400@20:00@-1;FAJR@1757134800@05:00@0;DHUHR@1757160000@12:00@0;" +
        "ASR@1757170800@15:00@0;MAGHRIB@1757181600@18:00@0;ISHA@1757188800@20:00@0;FAJR@1757221200@05:00@1;" +
        "DHUHR@1757246400@12:00@1;ASR@1757257200@15:00@1;MAGHRIB@1757268000@18:00@1;ISHA@1757275200@20:00@1|1"

    @Test
    fun withShowSunriseOffTheMirrorIsTheBuildBeforeSunrisesToTheByte() {
        // The bytes were taken with day 1 at day 0's own times.
        val taken = off.copy(schedule = listOf(carriedIsha) + day(0) + day(1, shift = 0))
        assertTrue(taken.sunriseClockTimes.isEmpty())
        assertEquals(offBytes, WidgetInputsMirror.serialize(taken))
    }

    @Test
    fun eachDaysSunriseIsAThirteenthFieldOnlyWhenThereIsOne() {
        val bytes = WidgetInputsMirror.serialize(on)
        assertEquals(WidgetInputsMirror.serialize(off) + "|0=06:00;1=06:01", bytes)
        assertEquals(on, WidgetInputsMirror.deserialize(bytes))
        assertEquals(off, WidgetInputsMirror.deserialize(WidgetInputsMirror.serialize(off)))
    }

    @Test
    fun aTwelveHourOrArabicIndicSunriseComesBackWhole() {
        val nbsp = Char(0x00A0)
        val indic = (0..9).map { Char(0x0660 + it) }
        val twelve = on.copy(sunriseClockTimes = mapOf(0 to "6:00${nbsp}AM", 1 to "${indic[6]}:${indic[0]}${indic[1]}${nbsp}ص"))
        assertEquals(twelve, WidgetInputsMirror.deserialize(WidgetInputsMirror.serialize(twelve)))
    }

    @Test
    fun aMirrorWithoutTheSunriseFieldReadsAsOff() {
        // The twelve-field shape every build before Sunrise wrote, with Show sunrise on: its times
        // carry SUNRISE, which never meant a row, and must not start meaning one now (D4).
        val older = offBytes.replace("FAJR=05:00;DHUHR", "FAJR=05:00;SUNRISE=06:00;DHUHR")
        val snapshot = WidgetInputsMirror.deserialize(older)!!
        assertTrue(snapshot.sunriseClockTimes.isEmpty())
        assertNull(WidgetContentBuilder.build(snapshot).sunrise)
        assertNull(WidgetContentBuilder.build(snapshot, midnight + 14 * hour).sunrise)
        // The eleven-, ten- and eight-field shapes read as off too.
        for (fields in listOf(11, 10, 8)) {
            val shorter = older.split("|").take(fields).joinToString("|")
            assertTrue(WidgetInputsMirror.deserialize(shorter)!!.sunriseClockTimes.isEmpty(), "$fields fields")
        }
    }

    @Test
    fun aMalformedSunriseEntryCostsThatEntryAlone() {
        val bytes = WidgetInputsMirror.serialize(off) + "|0=06:00;one=06:01;;2;1=06:01=x"
        val snapshot = WidgetInputsMirror.deserialize(bytes)!!
        assertEquals(mapOf(0 to "06:00", 1 to "06:01=x"), snapshot.sunriseClockTimes)
        assertEquals(off, snapshot.copy(sunriseClockTimes = emptyMap()))
    }

    // -- The content --------------------------------------------------------------------------

    /** The day whose rows [content] shows, told by its Fajr's time: 0 or 1. */
    private fun rowDay(content: WidgetContent): Int =
        if (content.rows.first { it.prayer == Prayer.FAJR }.clockTime == day(1)[0].clockTime) 1 else 0

    @Test
    fun withSunriseOnEveryMinuteDrawsTheSameAsOffWithTheRowDaysSunriseBeside() {
        // From the evening before the day of writing to past the end of the schedule, where the
        // content falls back to the moment of writing.
        var minute = midnight - 6 * hour
        val days = mutableSetOf<Int>()
        while (minute < midnight + 50 * hour) {
            val withSunrise = WidgetContentBuilder.build(on, minute)
            val without = WidgetContentBuilder.build(off, minute)
            assertNull(without.sunrise, "$minute")
            assertEquals(without, withSunrise.copy(sunrise = null), "$minute")
            assertEquals(ObligatoryPrayers, withSunrise.rows.map { it.prayer }, "$minute")
            val d = rowDay(withSunrise)
            days += d
            assertEquals(WidgetPrayerRow(Prayer.SUNRISE, "Sunrise · الشروق", "06:0$d", isCurrent = false), withSunrise.sunrise, "$minute")
            minute += 60
        }
        assertEquals(setOf(0, 1), days)
    }

    @Test
    fun beforeTheDaysFirstPrayerTheSunriseIsTheDayOfWritings() {
        // Between midnight and Fajr yesterday's Isha is current at day −1; the rows are the day of
        // writing's, and so is the sunrise, never day −1's.
        val content = WidgetContentBuilder.build(on, midnight + 1 * hour)
        assertTrue(content.rows.none { it.isCurrent })
        assertEquals("06:00", content.sunrise?.clockTime)
    }

    @Test
    fun fromTheNextDaysFajrTheSunriseIsTheNextDays() {
        assertEquals("06:00", WidgetContentBuilder.build(on, midnight + 29 * hour).sunrise?.clockTime)
        assertEquals("06:01", WidgetContentBuilder.build(on, midnight + 29 * hour + 60).sunrise?.clockTime)
    }

    @Test
    fun aDayWithoutASunriseHasNoRow() {
        val dayZeroOnly = on.copy(sunriseClockTimes = mapOf(0 to "06:00"))
        assertEquals("06:00", WidgetContentBuilder.build(dayZeroOnly, midnight + 14 * hour).sunrise?.clockTime)
        assertNull(WidgetContentBuilder.build(dayZeroOnly, midnight + 38 * hour).sunrise)
    }

    @Test
    fun theWriteTimeContentCarriesTheDayOfWritingsSunrise() {
        // `build(snapshot)`: the Settings › Widgets pictures, and the fallback once the schedule
        // has run out. Its rows are the day of writing's, so is its sunrise.
        assertEquals(WidgetContentBuilder.build(off), WidgetContentBuilder.build(on).copy(sunrise = null))
        assertEquals("06:00", WidgetContentBuilder.build(on).sunrise?.clockTime)
        assertNull(WidgetContentBuilder.build(off).sunrise)
        assertEquals("06:00", WidgetContentBuilder.build(on, midnight + 60 * hour).sunrise?.clockTime)
    }

    @Test
    fun theSunriseIsNamedAsTheRowsAreInEachInterface() {
        val names = mapOf(
            "en-US" to "Sunrise · الشروق",
            "ar-LY" to "الشروق",
            "fr-FR" to "Lever du soleil · الشروق",
            "tr-TR" to "Güneş · الشروق",
            "id-ID" to "Terbit · الشروق",
            "ur-PK" to "طلوعِ آفتاب",
            "bn-BD" to "সূর্যোদয় · الشروق",
        )
        for ((tag, name) in names) {
            val content = WidgetContentBuilder.build(on.copy(languageTag = tag), midnight + 14 * hour)
            assertEquals(WidgetPrayerRow(Prayer.SUNRISE, name, "06:00", isCurrent = false), content.sunrise, tag)
            assertEquals(WidgetContentBuilder.build(off.copy(languageTag = tag), midnight + 14 * hour), content.copy(sunrise = null), tag)
        }
    }

    // -- The list a card draws ------------------------------------------------------------------

    @Test
    fun aCardThatDrawsSunriseListsItAfterFajr() {
        val content = WidgetContentBuilder.build(on, midnight + 14 * hour)
        assertEquals(
            listOf(Prayer.FAJR, Prayer.SUNRISE, Prayer.DHUHR, Prayer.ASR, Prayer.MAGHRIB, Prayer.ISHA),
            content.listRows(withSunrise = true).map { it.prayer },
        )
        assertEquals(content.sunrise, content.listRows(withSunrise = true)[1])
        assertEquals(content.rows, content.listRows(withSunrise = true).filter { it.prayer != Prayer.SUNRISE })
    }

    @Test
    fun aCardThatDoesNotDrawSunriseListsTheRowsAlone() {
        val content = WidgetContentBuilder.build(on, midnight + 14 * hour)
        assertEquals(content.rows, content.listRows(withSunrise = false))
        val without = WidgetContentBuilder.build(off, midnight + 14 * hour)
        assertEquals(without.rows, without.listRows(withSunrise = true))
    }
}
